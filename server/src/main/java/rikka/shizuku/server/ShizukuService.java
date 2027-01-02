package rikka.shizuku.server;

import static android.Manifest.permission.WRITE_SECURE_SETTINGS;
import static rikka.shizuku.ShizukuApiConstants.ATTACH_APPLICATION_API_VERSION;
import static rikka.shizuku.ShizukuApiConstants.ATTACH_APPLICATION_PACKAGE_NAME;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_PERMISSION_GRANTED;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_SERVER_PATCH_VERSION;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_SERVER_SECONTEXT;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_SERVER_UID;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_SERVER_VERSION;
import static rikka.shizuku.ShizukuApiConstants.BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE;
import static rikka.shizuku.ShizukuApiConstants.REQUEST_PERMISSION_REPLY_ALLOWED;
import static rikka.shizuku.ShizukuApiConstants.REQUEST_PERMISSION_REPLY_IS_ONETIME;
import static rikka.shizuku.server.ServerConstants.MANAGER_APPLICATION_ID;
import static rikka.shizuku.server.ServerConstants.PERMISSION;
import static rikka.shizuku.server.ServerConstants.PERMISSION_UPSTREAM_API;

import android.app.ActivityOptions;
import android.app.ActivityThread;
import android.app.PendingIntent;
import android.content.Context;
import android.content.IContentProvider;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.UserInfo;
import android.ddm.DdmHandleAppName;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import kotlin.collections.ArraysKt;
import moe.shizuku.api.BinderContainer;
import moe.shizuku.common.util.BuildUtils;
import moe.shizuku.common.util.OsUtils;
import moe.shizuku.server.IStorageProxy;
import moe.shizuku.server.IShizukuApplication;
import rikka.hidden.compat.ActivityManagerApis;
import rikka.hidden.compat.DeviceIdleControllerApis;
import rikka.hidden.compat.PackageManagerApis;
import rikka.hidden.compat.PermissionManagerApis;
import rikka.hidden.compat.UserManagerApis;
import rikka.parcelablelist.ParcelableListSlice;
import rikka.rish.RishConfig;
import rikka.shizuku.ShizukuApiConstants;
import rikka.shizuku.server.api.IContentProviderUtils;
import rikka.shizuku.server.storage.StorageProxyImpl;
import rikka.shizuku.server.util.HandlerUtil;
import rikka.shizuku.server.util.UserHandleCompat;

public class ShizukuService extends Service<ShizukuUserServiceManager, ShizukuClientManager, ShizukuConfigManager> {

    public static void main(String[] args) {
        // 进程名必须和 starter.cpp 的 SERVER_NAME 一致，而且**不能**再用 "shizuku_server"：
        // 官方 Shizuku 的服务进程叫这个名字，同名会让 starter 的「杀旧进程」误伤对方，
        // 也让 ps / 崩溃日志里分不清两个管理器谁是谁。
        DdmHandleAppName.setAppName("shizako_server", 0);
        RishConfig.setLibraryPath(System.getProperty("shizuku.library.path"));

        // 启动即建审计日志文件，manager 端 tail 时不会报 No such file
        try {
            java.io.File audit = new java.io.File(AUDIT_LOG_PATH);
            if (!audit.exists()) {
                audit.getParentFile().mkdirs();
                audit.createNewFile();
            }
        } catch (Throwable ignored) {
        }

        Looper.prepareMainLooper();
        new ShizukuService();
        Looper.loop();
    }

    private static void waitSystemService(String name) {
        while (ServiceManager.getService(name) == null) {
            try {
                LOGGER.i("service " + name + " is not started, wait 1s.");
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                LOGGER.w(e.getMessage(), e);
            }
        }
    }

    public static ApplicationInfo getManagerApplicationInfo() {
        return PackageManagerApis.getApplicationInfoNoThrow(MANAGER_APPLICATION_ID, 0, 0);
    }

    @SuppressWarnings({"FieldCanBeLocal"})
    private final Handler mainHandler = new Handler(Looper.myLooper());
    //private final Context systemContext = HiddenApiBridge.getSystemContext();
    private final ShizukuClientManager clientManager;
    private final ShizukuConfigManager configManager;
    private final int managerAppId;

    /**
     * 特权存储代理（规格 F1）。延迟到头一次 getStorageProxy() 才建：大多数会话根本不用
     * 这个功能，没必要在启动路径上多建几个对象。
     */
    private volatile StorageProxyImpl storageProxy;

    public ShizukuService() {
        super();

        HandlerUtil.setMainHandler(mainHandler);

        LOGGER.i("starting server...");

        waitSystemService("package");
        waitSystemService(Context.ACTIVITY_SERVICE);
        waitSystemService(Context.USER_SERVICE);
        waitSystemService(Context.APP_OPS_SERVICE);

        ApplicationInfo ai = getManagerApplicationInfo();
        if (ai == null) {
            System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
        }

        assert ai != null;
        managerAppId = ai.uid;

        configManager = getConfigManager();
        clientManager = getClientManager();

        ApkChangedObservers.start(ai.sourceDir, () -> {
            if (getManagerApplicationInfo() == null) {
                LOGGER.w("manager app is uninstalled in user 0, exiting...");
                System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
            }
        });

        BinderSender.register(this);

        mainHandler.post(() -> {
            sendBinderToClient();
            sendBinderToManager();
        });
    }

    @Override
    public ShizukuUserServiceManager onCreateUserServiceManager() {
        return new ShizukuUserServiceManager();
    }

    @Override
    public ShizukuClientManager onCreateClientManager() {
        return new ShizukuClientManager(getConfigManager());
    }

    @Override
    public ShizukuConfigManager onCreateConfigManager() {
        return new ShizukuConfigManager();
    }

    // ---------------- 存储代理（规格 F1/F2/F5） ----------------

    @Override
    protected IStorageProxy getStorageProxyImpl() {
        StorageProxyImpl proxy = storageProxy;
        if (proxy == null) {
            synchronized (this) {
                proxy = storageProxy;
                if (proxy == null) {
                    proxy = new StorageProxyImpl(this);
                    storageProxy = proxy;
                }
            }
        }
        return proxy;
    }

    /**
     * 「存储代理」能力位（规格 F5）。管理器自己永远放行（它就是授权 UI）；
     * 第三方应用必须在通行证里被单独勾选 {@link ConfigManager#FLAG_STORAGE_PROXY}。
     */
    @Override
    public boolean checkStorageProxyPermission(int uid) {
        if (UserHandleCompat.getAppId(uid) == managerAppId) {
            return true;
        }
        ConfigPackageEntry entry = configManager.find(uid);
        return entry != null && entry.hasFlag(ConfigManager.FLAG_STORAGE_PROXY);
    }

    @Override
    public boolean checkCallerManagerPermission(String func, int callingUid, int callingPid) {
        return UserHandleCompat.getAppId(callingUid) == managerAppId;
    }

    private int checkCallingPermission() {
        try {
            return ActivityManagerApis.checkPermission(ServerConstants.PERMISSION,
                    Binder.getCallingPid(),
                    Binder.getCallingUid());
        } catch (Throwable tr) {
            LOGGER.w(tr, "checkCallingPermission");
            return PackageManager.PERMISSION_DENIED;
        }
    }

    @Override
    public boolean checkCallerPermission(String func, int callingUid, int callingPid, @Nullable ClientRecord clientRecord) {
        boolean allowed;
        if (UserHandleCompat.getAppId(callingUid) == managerAppId) {
            allowed = true;
        } else if (clientRecord != null) {
            // Attached clients are authorized by the server-side grant record
            // (ClientRecord.allowed, persisted in the server config). This keeps
            // apps built with the official Shizuku-API working: they hold no
            // Shizaku permission (undefined on this side), but went through the
            // same user-confirmation dialog, so record.allowed is the source of
            // truth. This restores the pre-refactor upstream semantics.
            allowed = clientRecord.allowed;
        } else {
            allowed = checkCallingPermission() == PackageManager.PERMISSION_GRANTED;
        }
        // 调用审计：记录哪个应用调用了哪个特权 API
        auditCall(func, callingUid, callingPid, allowed);
        return allowed;
    }

    private static final String AUDIT_LOG_PATH = "/data/local/tmp/shizako-api.log";
    /** 哨兵文件：存在 = manager 里把「记录 API 调用日志」关掉了，直接不写日志 */
    private static final String AUDIT_LOG_OFF_PATH = "/data/local/tmp/shizako-api.log.off";
    private static final long AUDIT_LOG_MAX_BYTES = 512L * 1024L;

    /** 限流去重：同 uid+func 的调用 1 秒内只记一次，防止高频 API 刷爆日志 */
    private static int lastAuditUid = Integer.MIN_VALUE;
    private static String lastAuditFunc = null;
    private static long lastAuditTime = 0L;

    // 【性能】审计在「每一笔特权调用」的检查路径上（transactRemote 也走这里），写入端必须省：
    // - 时间戳格式化器只建一次（synchronized 复用），不再每次 new SimpleDateFormat；
    // - 保持一个追加中的 FileOutputStream + 内存字节计数，不再每条 open/write/close；
    // - 轮转只在内存计数超过阈值时做，不再每条都 stat 文件长度。
    private static final java.text.SimpleDateFormat AUDIT_STAMP =
            new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US);
    private static java.io.FileOutputStream auditOut = null;
    private static long auditWritten = -1L;

    /**
     * 每次特权 API 调用审计：时间,uid,pid,func,allowed。
     * 写 /data/local/tmp/shizako-api.log（server 为 shell/root uid 可写），
     * 超过 512KB 轮转。manager 的「API 调用日志」页面经 server 读取展示。
     *
     * 开关：manager 设置里关掉「记录 API 调用日志」时会创建 {@link #AUDIT_LOG_OFF_PATH}，
     * server 与 manager 是两个进程/身份，用哨兵文件通信最省事（无需 IPC）。
     */
    private void auditCall(String func, int uid, int pid, boolean allowed) {
        long now = System.currentTimeMillis();

        synchronized (ShizukuService.class) {
            // 1 秒内同 uid 同 API 去重（不再为去重拼 key 字符串）
            if (uid == lastAuditUid && lastAuditFunc != null && lastAuditFunc.equals(func)
                    && now - lastAuditTime < 1000L) {
                return;
            }
            lastAuditUid = uid;
            lastAuditFunc = func;
            lastAuditTime = now;
        }

        writeAuditLine(func, uid, pid, allowed, null);
    }

    /**
     * 带明细列的审计（存储代理等需要记「操作 + 目标 + 结果」的 API，规格 F5）。
     *
     * 与 {@link #auditCall} 共用同一个文件 / 轮转 / 开关；前 5 列格式不变，第 6 列追加
     * 分号分隔的明细（与批量功能的 ApiAuditLog 同一套约定），日志页不需要改解析：
     * `MM-dd HH:mm:ss,uid,pid,func,allow,src=storage;op=…;target=…#hash;result=…`
     *
     * **不做 1 秒去重**：一次操作只调一次这里，去重反而会把「备份成功」这条记录吞掉。
     */
    public static void auditDetail(String func, String detail) {
        writeAuditLine(func, Binder.getCallingUid(), Binder.getCallingPid(), true, detail);
    }

    private static void writeAuditLine(String func, int uid, int pid, boolean allowed, @Nullable String detail) {
        try {
            if (new java.io.File(AUDIT_LOG_OFF_PATH).exists()) {
                return; // 用户在设置里关掉了日志
            }
            long now = System.currentTimeMillis();

            synchronized (ShizukuService.class) {
                String stamp;
                synchronized (AUDIT_STAMP) {
                    stamp = AUDIT_STAMP.format(new java.util.Date(now));
                }

                StringBuilder sb = new StringBuilder(128);
                sb.append(stamp).append(',').append(uid).append(',').append(pid).append(',')
                        .append(func).append(',').append(allowed ? "allow" : "deny");
                if (detail != null && !detail.isEmpty()) {
                    // 换行会破坏「一行一条」，统一压成空格（时间戳里没有换行，安全）
                    sb.append(',').append(detail.replace('\n', ' ').replace('\r', ' '));
                }
                String line = sb.append('\n').toString();
                byte[] bytes = line.getBytes(java.nio.charset.StandardCharsets.UTF_8);

                try {
                    java.io.File file = new java.io.File(AUDIT_LOG_PATH);
                    long diskLen = file.exists() ? file.length() : 0L;
                    if (auditOut == null || diskLen != auditWritten) {
                        // 第一次 / 外部「清空日志」删除或截断了文件：以磁盘为准重开，
                        // 否则追加偏移会落在旧位置（出现空洞 / 写进已删除的 inode）。
                        try { if (auditOut != null) auditOut.close(); } catch (Throwable ignored) { }
                        auditWritten = diskLen;
                        auditOut = new java.io.FileOutputStream(file, true);
                    }
                    if (auditWritten > AUDIT_LOG_MAX_BYTES) {
                        // 轮转：旧文件挪走，只保留一份
                        try { auditOut.close(); } catch (Throwable ignored) { }
                        auditOut = null;
                        java.io.File old = new java.io.File(AUDIT_LOG_PATH + ".old");
                        if (old.exists()) old.delete();
                        file.renameTo(old);
                        auditOut = new java.io.FileOutputStream(file, true);
                        auditWritten = 0L;
                    }
                    auditOut.write(bytes);
                    auditOut.flush();
                    auditWritten += bytes.length;
                } catch (Throwable t) {
                    // 写失败（磁盘满 / 权限变动）：关掉流，下一笔再重试
                    try { if (auditOut != null) auditOut.close(); } catch (Throwable ignored) { }
                    auditOut = null;
                    auditWritten = -1L;
                }
            }
        } catch (Throwable ignored) {
            // 审计失败不影响主流程
        }
    }

    @Override
    public void exit() {
        enforceManagerPermission("exit");
        LOGGER.i("exit");
        // 退出前把待写配置落盘：10 秒延迟写盘期间退出会丢掉刚撤销的授权记录
        try {
            configManager.flush();
        } catch (Throwable t) {
            LOGGER.w(t, "flush config on exit");
        }
        System.exit(0);
    }

    @Override
    public void attachUserService(IBinder binder, Bundle options) {
        enforceManagerPermission("func");

        super.attachUserService(binder, options);
    }

    @Override
    public void attachApplication(IShizukuApplication application, Bundle args) {
        if (application == null || args == null) {
            return;
        }

        String requestPackageName = args.getString(ATTACH_APPLICATION_PACKAGE_NAME);
        if (requestPackageName == null) {
            return;
        }
        int apiVersion = args.getInt(ATTACH_APPLICATION_API_VERSION, -1);

        int callingPid = Binder.getCallingPid();
        int callingUid = Binder.getCallingUid();
        boolean isManager;
        ClientRecord clientRecord;

        List<String> packages = PackageManagerApis.getPackagesForUidNoThrow(callingUid);
        if (!packages.contains(requestPackageName)) {
            LOGGER.w("Request package " + requestPackageName + "does not belong to uid " + callingUid);
            throw new SecurityException("Request package " + requestPackageName + "does not belong to uid " + callingUid);
        }

        isManager = MANAGER_APPLICATION_ID.equals(requestPackageName);

        // 关键：必须在 if **外面**先查一次。
        // 原来只在「findClient == null」的分支里给 clientRecord 赋值，于是同一个 (uid, pid)
        // 第二次 attach 时它一直是 null，走到下面 requireNonNull 直接抛 NPE →
        // bindApplication 不送达 → 客户端 binderReady 永远 false，该应用在进程重启前彻底不可用，
        // 而且 UI 上完全看不出来（binder 明明「在」）。
        // 重复 attach 在真机上是常态：服务端双推（uid 回调与进程回调并发）、多进程应用重复
        // requestBinder、以及 pid 复用都会走到这里。
        // 复用 / 替换 (uid, pid) 的客户端记录统一交给 attachClient：
        // - 同一 binder 重复 attach（服务端双推、多进程 requestBinder）直接复用；
        // - binder 变了（进程重启后 pid 复用）则换新记录，不能继续持有旧 client binder，
        //   否则权限结果仍派发给已死的对象；旧记录的死亡回调也不会误删新记录。
        synchronized (this) {
            clientRecord = clientManager.attachClient(callingUid, callingPid, application, requestPackageName, apiVersion);
        }
        if (clientRecord == null) {
            LOGGER.w("Add client failed");
            return;
        }

        LOGGER.d("attachApplication: %s %d %d", requestPackageName, callingUid, callingPid);

        int replyServerVersion = ShizukuApiConstants.SERVER_VERSION;
        if (apiVersion == -1) {
            // ShizukuBinderWrapper has adapted API v13 in dev.rikka.shizuku:api 12.2.0, however
            // attachApplication in 12.2.0 is still old, so that server treat the client as pre 13.
            // This finally cause transactRemote fails.
            // So we can pass 12 here to pretend we are v12 server.
            replyServerVersion = 12;
        }

        Bundle reply = new Bundle();
        reply.putInt(BIND_APPLICATION_SERVER_UID, OsUtils.getUid());
        reply.putInt(BIND_APPLICATION_SERVER_VERSION, replyServerVersion);
        reply.putString(BIND_APPLICATION_SERVER_SECONTEXT, OsUtils.getSELinuxContext());
        reply.putInt(BIND_APPLICATION_SERVER_PATCH_VERSION, ShizukuApiConstants.SERVER_PATCH_VERSION);
        if (!isManager) {
            // clientRecord 现在保证非 null（上面已提前查/建）；仍然写成判空形式，
            // 是为了万一将来有人改动上面的流程也不会再炸出一个 NPE 把 bindApplication 吞掉。
            reply.putBoolean(BIND_APPLICATION_PERMISSION_GRANTED, clientRecord != null && clientRecord.allowed);
            reply.putBoolean(BIND_APPLICATION_SHOULD_SHOW_REQUEST_PERMISSION_RATIONALE, false);
        } else {
            try {
                PermissionManagerApis.grantRuntimePermission(MANAGER_APPLICATION_ID,
                        WRITE_SECURE_SETTINGS, UserHandleCompat.getUserId(callingUid));
            } catch (Throwable e) {
                // WRITE_SECURE_SETTINGS 只是管理器部分功能的可选能力。部分 Android 16 ROM
                // 会在这里抛 SecurityException；若它穿透到 Binder 客户端，下面的
                // bindApplication 就不会送达，第三方 bindUserService 会永久停在连接中。
                LOGGER.w(e, "grant WRITE_SECURE_SETTINGS");
            }
        }
        try {
            application.bindApplication(reply);
        } catch (Throwable e) {
            LOGGER.w(e, "attachApplication");
        }
    }

    @Override
    public void showPermissionConfirmation(int requestCode, @NonNull ClientRecord clientRecord, int callingUid, int callingPid, int userId) {
        ApplicationInfo ai = PackageManagerApis.getApplicationInfoNoThrow(clientRecord.packageName, 0, userId);
        if (ai == null) {
            return;
        }

        PackageInfo pi = PackageManagerApis.getPackageInfoNoThrow(MANAGER_APPLICATION_ID, 0, userId);
        UserInfo userInfo = UserManagerApis.getUserInfo(userId);
        boolean isWorkProfileUser = BuildUtils.atLeast30() ?
                "android.os.usertype.profile.MANAGED".equals(userInfo.userType) :
                (userInfo.flags & UserInfo.FLAG_MANAGED_PROFILE) != 0;
        if (pi == null && !isWorkProfileUser) {
            LOGGER.w("Manager not found in non work profile user %d. Revoke permission", userId);
            clientRecord.dispatchRequestPermissionResult(requestCode, false);
            return;
        }

        // 管理器进程可能已被系统回收：这个 Intent 会把它**冷启动**，而冷启动出来的进程
        // 手里没有 binder（只有服务启动时推过一次）。这时弹窗照样能显示，但点「确定」后
        // dispatchPermissionConfirmationResult 没有 binder、异常被吞，用户看到的是
        // 「点了确定没授权，回管理器里手动授一次才生效」。先把 binder 推过去再起弹窗。
        try {
            sendBinderToManager();
        } catch (Throwable tr) {
            LOGGER.w("showPermissionConfirmation: sendBinderToManager failed: %s", tr);
        }

        Intent intent = new Intent(ServerConstants.REQUEST_PERMISSION_ACTION)
                .setPackage(MANAGER_APPLICATION_ID)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
                .putExtra("uid", callingUid)
                .putExtra("pid", callingPid)
                .putExtra("requestCode", requestCode)
                .putExtra("applicationInfo", ai);
        int userIdToUse = isWorkProfileUser ? 0 : userId;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ 收紧了后台启动 Activity（BAL）：服务进程直接 startActivity 会被系统
            // 静默丢掉 —— 用户在终端里敲 rish / MT 管理器首次请求权限时只会看到 “Request timeout”，
            // 连授权弹窗都不会出现。用 PendingIntent + BACKGROUND_ACTIVITY_START_ALLOWED 发送，
            // 等同于用户自己点的行为。
            // 注意：server 跑在 app_process 里，默认没有 ActivityThread（currentActivityThread()
            // 为 null），旧代码直接调 .getSystemContext() 每次必 NPE 并静默回退到被 BAL 拦的
            // startActivity —— 这条安全路径从未生效。system context 由
            // [obtainSystemContextForPendingIntent] 懒初始化。
            try {
                Context systemContext = obtainSystemContextForPendingIntent();
                if (systemContext != null) {
                    PendingIntent pendingIntent = PendingIntent.getActivity(
                            systemContext,
                            requestCode,
                            intent,
                            PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                    if (pendingIntent != null) {
                        ActivityOptions options = ActivityOptions.makeBasic();
                        options.setPendingIntentBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        pendingIntent.send(null, 0, null, null, null, null, options.toBundle());
                        return;
                    }
                }
            } catch (Throwable e) {
                LOGGER.w(e, "showPermissionConfirmation: pending intent path failed, fallback to startActivity");
            }
        }
        ActivityManagerApis.startActivityNoThrow(intent, null, userIdToUse);
    }

    /**
     * 给授权弹窗的 PendingIntent 用的 system Context（仅 API 34+ 需要）。
     *
     * server 是 app_process 守护进程，默认没有 ActivityThread：直接取
     * `ActivityThread.currentActivityThread().getSystemContext()` 必 NPE（旧实现就是这样
     * 每次都落回 fallback）。这里与 user service starter（见 `UserService.create`）同样
     * 做法：调用一次 `ActivityThread.systemMain()` 建立它。
     *
     * ActivityThread 的构造会创建 Handler（`Handler.<init>` 要求当前线程已有 Looper），
     * 而这里通常在 binder 线程被调用 —— 直接调会抛
     * “Can't create handler inside thread ... that has not called Looper.prepare()”。
     * 所以放到一条专用的、带 Looper 守护线程里初始化；拿到 system context 后该线程继续
     * `Looper.loop()` 处理 Handler 消息。结果（成功 / 永久失败）缓存，失败时返回 null，
     * 调用方沿用旧的 startActivity 路径。
     */
    private static volatile Context sPendingIntentSystemContext;
    private static volatile boolean sSystemContextUnavailable;

    private static Context obtainSystemContextForPendingIntent() {
        Context cached = sPendingIntentSystemContext;
        if (cached != null) return cached;
        if (sSystemContextUnavailable) return null;
        synchronized (ShizukuService.class) {
            cached = sPendingIntentSystemContext;
            if (cached != null) return cached;
            if (sSystemContextUnavailable) return null;

            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            final Context[] result = new Context[1];
            final Throwable[] error = new Throwable[1];
            try {
                Thread thread = new Thread(() -> {
                    try {
                        Looper.prepare();
                        ActivityThread activityThread = ActivityThread.currentActivityThread();
                        if (activityThread == null) {
                            activityThread = ActivityThread.systemMain();
                        }
                        Context systemContext = activityThread.getSystemContext();
                        // PendingIntent.getActivity 会以 context 的包名去 getIntentSender：
                        // system context 的包名是 "android"（uid 1000），shell（uid 2000）创建
                        // 会被拒（"is not allowed to send as package android"）。换成 server 自己
                        // uid 所属的包（shell 身份即 com.android.shell）；root 仍用 system context。
                        Context result0 = systemContext;
                        try {
                            int myUid = android.os.Process.myUid();
                            if (myUid != 0 && systemContext != null) {
                                java.util.List<String> pkgs = PackageManagerApis.getPackagesForUidNoThrow(myUid);
                                if (pkgs != null && !pkgs.isEmpty() && pkgs.get(0) != null) {
                                    result0 = systemContext.createPackageContext(
                                            pkgs.get(0), Context.CONTEXT_IGNORE_SECURITY);
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                        result[0] = result0;
                        latch.countDown();
                        Looper.loop();
                    } catch (Throwable e) {
                        error[0] = e;
                        latch.countDown();
                    }
                }, "shizako-permission-dialog");
                thread.setDaemon(true);
                thread.start();
                if (latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
                        && result[0] != null && error[0] == null) {
                    sPendingIntentSystemContext = result[0];
                    LOGGER.i("obtainSystemContextForPendingIntent: system context ready");
                    return result[0];
                }
            } catch (Throwable e) {
                error[0] = e;
            }
            sSystemContextUnavailable = true;
            LOGGER.w(error[0] != null ? error[0] : new IllegalStateException("system context unavailable"),
                    "obtainSystemContextForPendingIntent failed; PendingIntent path disabled");
            return null;
        }
    }

    @Override
    public void dispatchPermissionConfirmationResult(int requestUid, int requestPid, int requestCode, Bundle data) throws RemoteException {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("dispatchPermissionConfirmationResult called not from the manager package");
            return;
        }

        if (data == null) {
            return;
        }

        boolean allowed = data.getBoolean(REQUEST_PERMISSION_REPLY_ALLOWED);
        boolean onetime = data.getBoolean(REQUEST_PERMISSION_REPLY_IS_ONETIME);

        LOGGER.i("dispatchPermissionConfirmationResult: uid=%d, pid=%d, requestCode=%d, allowed=%s, onetime=%s",
                requestUid, requestPid, requestCode, Boolean.toString(allowed), Boolean.toString(onetime));

        List<ClientRecord> records = clientManager.findClients(requestUid);
        List<String> packages = new ArrayList<>();
        if (records.isEmpty()) {
            LOGGER.w("dispatchPermissionConfirmationResult: no client for uid %d was found", requestUid);
        } else {
            for (ClientRecord record : records) {
                packages.add(record.packageName);
                record.allowed = allowed;
                if (record.pid == requestPid) {
                    record.dispatchRequestPermissionResult(requestCode, allowed);
                }
            }
        }

        if (!onetime) {
            configManager.update(requestUid, packages, ConfigManager.MASK_PERMISSION, allowed ? ConfigManager.FLAG_ALLOWED : ConfigManager.FLAG_DENIED);
        }

        if (!onetime && allowed) {
            int userId = UserHandleCompat.getUserId(requestUid);

            for (String packageName : PackageManagerApis.getPackagesForUidNoThrow(requestUid)) {
                PackageInfo pi = PackageManagerApis.getPackageInfoNoThrow(packageName, PackageManager.GET_PERMISSIONS, userId);
                if (pi == null || pi.requestedPermissions == null) {
                    continue;
                }

                // 必须授予客户端**实际声明**的那个权限名：用官方 dev.rikka.shizuku:api 构建的应用
                // 只声明上游包名 moe.shizuku.manager.permission.API_V23，只按我们自己的
                // com.churan.shizako.permission.API_V23 去 grant 会被系统忽略 —— 用户看到的就是
                // 「在授权弹窗点确定后客户端仍然没有权限，回管理器手动授一次才生效」。
                // （updateFlagsForUid 里早就有这段回退，这里是授权弹窗那条路径漏了。）
                String permission;
                if (ArraysKt.contains(pi.requestedPermissions, PERMISSION)) {
                    permission = PERMISSION;
                } else if (ArraysKt.contains(pi.requestedPermissions, PERMISSION_UPSTREAM_API)) {
                    permission = PERMISSION_UPSTREAM_API;
                } else {
                    continue;
                }

                try {
                    if (allowed) {
                        PermissionManagerApis.grantRuntimePermission(packageName, permission, userId);
                    } else {
                        PermissionManagerApis.revokeRuntimePermission(packageName, permission, userId);
                    }
                    LOGGER.i("dispatchPermissionConfirmationResult: %s runtime permission %s for %s",
                            allowed ? "grant" : "revoke", permission, packageName);
                } catch (Throwable tr) {
                    LOGGER.w("dispatchPermissionConfirmationResult: update %s failed: %s", packageName, tr);
                }
            }
        }
    }

    private int getFlagsForUidInternal(int uid, int mask, boolean allowRuntimePermission) {
        ShizukuConfig.PackageEntry entry = configManager.find(uid);
        if (entry != null) {
            return entry.flags & mask;
        }

        if (allowRuntimePermission && (mask & ConfigManager.MASK_PERMISSION) != 0) {
            int userId = UserHandleCompat.getUserId(uid);
            for (String packageName : PackageManagerApis.getPackagesForUidNoThrow(uid)) {
                PackageInfo pi = PackageManagerApis.getPackageInfoNoThrow(packageName, PackageManager.GET_PERMISSIONS, userId);
                if (pi == null || pi.requestedPermissions == null) {
                    continue;
                }

                String permission;
                if (ArraysKt.contains(pi.requestedPermissions, PERMISSION)) {
                    permission = PERMISSION;
                } else if (ArraysKt.contains(pi.requestedPermissions, PERMISSION_UPSTREAM_API)) {
                    permission = PERMISSION_UPSTREAM_API;
                } else {
                    continue;
                }

                try {
                    if (PermissionManagerApis.checkPermission(permission, uid) == PackageManager.PERMISSION_GRANTED) {
                        return ConfigManager.FLAG_ALLOWED;
                    }
                } catch (Throwable e) {
                    LOGGER.w("getFlagsForUid");
                }
            }
        }
        return 0;
    }

    @Override
    public int getFlagsForUid(int uid, int mask) {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("updateFlagsForUid is allowed to be called only from the manager");
            return 0;
        }
        return getFlagsForUidInternal(uid, mask, true);
    }

    @Override
    public void updateFlagsForUid(int uid, int mask, int value) throws RemoteException {
        if (UserHandleCompat.getAppId(Binder.getCallingUid()) != managerAppId) {
            LOGGER.w("updateFlagsForUid is allowed to be called only from the manager");
            return;
        }

        int userId = UserHandleCompat.getUserId(uid);

        // 本次写进配置的包名。必须带上：配置记录的 packages 是「这个 uid 下算哪些包」
        // 的依据（见 getApplications 的匹配逻辑），记录写成空的会让应用在刷新后消失。
        List<String> packages = new ArrayList<>();

        if ((mask & ConfigManager.MASK_PERMISSION) != 0) {
            boolean allowed = (value & ConfigManager.FLAG_ALLOWED) != 0;
            boolean denied = (value & ConfigManager.FLAG_DENIED) != 0;

            List<ClientRecord> records = clientManager.findClients(uid);
            for (ClientRecord record : records) {
                if (allowed) {
                    record.allowed = true;
                    // 授权后把正在运行的客户端进程也重启一下（与撤销分支对称）。
                    // 理由：部分客户端（如 MT 管理器）在启动时把「请求 Shell 权限失败」
                    // 的状态缓存在进程里，之后在管理器应用列表里补授权，它们不重启就一直
                    // 用着旧的失败壳并提示「请求 Shell 权限超时…请关闭授权再重新启动」。
                    // 管理器这边直接把进程停掉，用户再回到该应用时一定以新进程重新建立
                    // binder 并读到新授权，不用手动强停。
                    // 弹窗内授权（dispatchPermissionConfirmationResult）不走这里：那条路径
                    // 客户端正在等待权限结果，收到后自己继续，不能把等待者杀掉。
                    ActivityManagerApis.forceStopPackageNoThrow(record.packageName, UserHandleCompat.getUserId(record.uid));
                } else {
                    record.allowed = false;
                    ActivityManagerApis.forceStopPackageNoThrow(record.packageName, UserHandleCompat.getUserId(record.uid));
                    onPermissionRevoked(record.packageName);
                }
            }

            for (String packageName : PackageManagerApis.getPackagesForUidNoThrow(uid)) {
                PackageInfo pi = PackageManagerApis.getPackageInfoNoThrow(packageName, PackageManager.GET_PERMISSIONS, userId);
                if (pi == null || pi.requestedPermissions == null) {
                    continue;
                }

                // 用官方 dev.rikka.shizuku:api 构建的应用只声明上游权限名，它们一样会
                // 出现在列表里；授/撤运行时权限必须用它实际声明的那一个，否则会抛异常。
                String permission;
                if (ArraysKt.contains(pi.requestedPermissions, PERMISSION)) {
                    permission = PERMISSION;
                } else if (ArraysKt.contains(pi.requestedPermissions, PERMISSION_UPSTREAM_API)) {
                    permission = PERMISSION_UPSTREAM_API;
                } else {
                    continue;
                }

                packages.add(packageName);

                int deviceId = 0;//Context.DEVICE_ID_DEFAULT
                try {
                    if (allowed) {
                        PermissionManagerApis.grantRuntimePermission(packageName, permission, userId);
                    } else {
                        PermissionManagerApis.revokeRuntimePermission(packageName, permission, userId);
                    }
                } catch (Throwable e) {
                    // 单个包失败不能中断整轮：否则下面的配置写入也被跳过，
                    // 结果就是授权记录压根没落下。
                    LOGGER.w(e, "updateFlagsForUid: " + (allowed ? "grant " : "revoke ") + packageName);
                }

                // 撤销后清掉该包残留的 user service：record 路径已经清过一遍，
                // 这里覆盖没有 client record 的包，避免被撤权的应用继续持有服务进程
                if (!allowed) {
                    getUserServiceManager().removeUserServicesForPackage(packageName);
                }
            }
        }

        boolean proxyTouched = (mask & ConfigManager.FLAG_STORAGE_PROXY) != 0;
        if (proxyTouched) {
            boolean proxyEnabled = (value & ConfigManager.FLAG_STORAGE_PROXY) != 0;
            LOGGER.i("updateFlagsForUid: storage proxy %s for uid %d",
                    proxyEnabled ? "grant" : "revoke", uid);
            // 只写能力位时也要把「这个 uid 下算哪些包」带进配置：getApplications 按
            // packages 匹配，记录写成空的会让应用从应用管理列表里消失。
            if (packages.isEmpty()) {
                packages.addAll(PackageManagerApis.getPackagesForUidNoThrow(uid));
            }
        }

        configManager.update(uid, packages.isEmpty() ? null : packages, mask, value);
        // 授权/撤销立即落盘，不依赖 10 秒延迟
        configManager.flush();
    }

    private void onPermissionRevoked(String packageName) {
        // TODO add runtime permission listener
        getUserServiceManager().removeUserServicesForPackage(packageName);
    }

    private ParcelableListSlice<PackageInfo> getApplications(int userId) {
        List<PackageInfo> list = new ArrayList<>();
        List<Integer> users = new ArrayList<>();
        if (userId == -1) {
            users.addAll(ApiCompat.getUserIdsNoThrow());
        } else {
            users.add(userId);
        }

        for (int user : users) {
            for (PackageInfo pi : ApiCompat.getInstalledPackagesNoThrow(PackageManager.GET_META_DATA | PackageManager.GET_PERMISSIONS, user)) {
                if (Objects.equals(MANAGER_APPLICATION_ID, pi.packageName)) continue;
                if (pi.applicationInfo == null) continue;

                int uid = pi.applicationInfo.uid;
                int flags = 0;
                ShizukuConfig.PackageEntry entry = configManager.find(uid);
                if (entry != null) {
                    // packages 为空的记录视为「不限定包名」。
                    // 服务启动之后才新建的记录（应用在服务启动后才安装 / 才被授权）以及
                    // 旧版本写坏的 shizuku.json 里都可能是空 packages；这种记录如果按
                    // 「包名不在记录里」把应用剔掉，表现就是：在「应用管理」里给一个应用
                    // 授权，刷新之后它整条从列表里消失。
                    if (entry.packages != null && !entry.packages.isEmpty()
                            && !entry.packages.contains(pi.packageName))
                        continue;
                    // 除权限位外也带存储代理位：只勾了存储代理（没有权限位）的记录同样要在
                    // 列表里出现，否则存储代理授权 UI 看不到、也撤销不了。
                    flags = entry.flags & (ConfigManager.MASK_PERMISSION | ConfigManager.FLAG_STORAGE_PROXY);
                }

                if (flags != 0) {
                    list.add(pi);
                } else if (pi.applicationInfo.metaData != null
                        && pi.applicationInfo.metaData.getBoolean("moe.shizuku.client.V3_SUPPORT", false)
                        && pi.requestedPermissions != null
                        && (ArraysKt.contains(pi.requestedPermissions, PERMISSION)
                        || ArraysKt.contains(pi.requestedPermissions, PERMISSION_UPSTREAM_API))) {
                    list.add(pi);
                }
            }

        }
        return new ParcelableListSlice<>(list);
    }

    @Override
    public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        //LOGGER.d("transact: code=%d, calling uid=%d", code, Binder.getCallingUid());
        if (code == ServerConstants.BINDER_TRANSACTION_getApplications) {
            data.enforceInterface(ShizukuApiConstants.BINDER_DESCRIPTOR);
            enforceManagerPermission("getApplications");
            int userId = data.readInt();
            ParcelableListSlice<PackageInfo> result = getApplications(userId);
            reply.writeNoException();
            result.writeToParcel(reply, android.os.Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    void sendBinderToClient() {
        for (int userId : ApiCompat.getUserIdsNoThrow()) {
            sendBinderToClient(this, userId);
        }
    }

    private static void sendBinderToClient(Binder binder, int userId) {
        try {
            for (PackageInfo pi : ApiCompat.getInstalledPackagesNoThrow(PackageManager.GET_PERMISSIONS, userId)) {
                if (pi == null || pi.requestedPermissions == null)
                    continue;

                // PERMISSION_UPSTREAM_API: apps built with the official
                // dev.rikka.shizuku:api (e.g. MT Manager) only request the upstream
                // permission name. Without this branch they get no binder when they
                // are already running at server start, only on their next uid event.
                if (ArraysKt.contains(pi.requestedPermissions, PERMISSION)
                        || ArraysKt.contains(pi.requestedPermissions, PERMISSION_UPSTREAM_API)) {
                    sendBinderToUserApp(binder, pi.packageName, userId);
                }
            }
        } catch (Throwable tr) {
            LOGGER.e("exception when call getInstalledPackages", tr);
        }
    }

    void sendBinderToManager() {
        sendBinderToManger(this);
    }

    private static void sendBinderToManger(Binder binder) {
        for (int userId : ApiCompat.getUserIdsNoThrow()) {
            sendBinderToManger(binder, userId);
        }
    }

    static void sendBinderToManger(Binder binder, int userId) {
        sendBinderToUserApp(binder, MANAGER_APPLICATION_ID, userId);
    }

    static void sendBinderToUserApp(Binder binder, String packageName, int userId) {
        sendBinderToUserApp(binder, packageName, userId, true);
    }

    static void sendBinderToUserApp(Binder binder, String packageName, int userId, boolean retry) {
        try {
            DeviceIdleControllerApis.addPowerSaveTempWhitelistApp(packageName, 30 * 1000, userId,
                    316/* PowerExemptionManager#REASON_SHELL */, "shell");
            LOGGER.v("Add %d:%s to power save temp whitelist for 30s", userId, packageName);
        } catch (Throwable tr) {
            LOGGER.e(tr, "Failed to add %d:%s to power save temp whitelist", userId, packageName);
        }

        String name = packageName + ".shizuku";
        IContentProvider provider = null;

        /*
         When we pass IBinder through binder (and really crossed process), the receive side (here is system_server process)
         will always get a new instance of android.os.BinderProxy.

         In the implementation of getContentProviderExternal and removeContentProviderExternal, received
         IBinder is used as the key of a HashMap. But hashCode() is not implemented by BinderProxy, so
         removeContentProviderExternal will never work.

         Luckily, we can pass null. When token is token, count will be used.
         */
        IBinder token = null;

        try {
            provider = ActivityManagerApis.getContentProviderExternal(name, userId, token, name);
            if (provider == null) {
                LOGGER.e("provider is null %s %d", name, userId);
                return;
            }
            if (!provider.asBinder().pingBinder()) {
                LOGGER.e("provider is dead %s %d", name, userId);

                if (retry) {
                    // For unknown reason, sometimes this could happens
                    // Kill Shizuku app and try again could work
                    ActivityManagerApis.forceStopPackageNoThrow(packageName, userId);
                    LOGGER.e("kill %s in user %d and try again", packageName, userId);
                    Thread.sleep(1000);
                    sendBinderToUserApp(binder, packageName, userId, false);
                }
                return;
            }

            if (!retry) {
                LOGGER.e("retry works");
            }

            Bundle extra = new Bundle();
            // NOTE: this extra key is an internal protocol constant shared with the
            // Shizuku-API library (api/provider, MIT). It must stay in sync with
            // ShizukuProvider.EXTRA_BINDER to keep the binder handshake working.
            extra.putParcelable("moe.shizuku.privileged.api.intent.extra.BINDER", new BinderContainer(binder));

            Bundle reply = IContentProviderUtils.callCompat(provider, null, name, "sendBinder", null, extra);
            if (reply != null) {
                LOGGER.i("send binder to user app %s in user %d", packageName, userId);
            } else {
                LOGGER.w("failed to send binder to user app %s in user %d", packageName, userId);
            }
        } catch (Throwable tr) {
            LOGGER.e(tr, "failed send binder to user app %s in user %d", packageName, userId);
        } finally {
            if (provider != null) {
                try {
                    ActivityManagerApis.removeContentProviderExternal(name, token);
                } catch (Throwable tr) {
                    LOGGER.w(tr, "removeContentProviderExternal");
                }
            }
        }
    }

    // ------ Sui only ------

    @Override
    public void dispatchPackageChanged(Intent intent) throws RemoteException {

    }

    @Override
    public boolean isHidden(int uid) throws RemoteException {
        return false;
    }
}
