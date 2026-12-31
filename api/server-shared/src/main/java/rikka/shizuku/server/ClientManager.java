package rikka.shizuku.server;

import android.os.IBinder;
import android.os.RemoteException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import moe.shizuku.server.IShizukuApplication;
import rikka.shizuku.server.util.Logger;

public class ClientManager<ConfigMgr extends ConfigManager> {

    protected static final Logger LOGGER = new Logger("UserServiceRecord");

    private final ConfigMgr configManager;
    private final List<ClientRecord> clientRecords = Collections.synchronizedList(new ArrayList<>());

    public ClientManager(ConfigMgr configManager) {
        this.configManager = configManager;
    }

    public ConfigMgr getConfigManager() {
        return configManager;
    }

    /**
     * clientRecords 是 synchronizedList，但迭代仍必须在同一把锁下进行。
     * 这里所有访问（查询、增删、死亡回调）统一锁 ClientManager 实例，避免 Binder
     * 线程并发 attach / 进程死亡清理时在权限检查热路径上抛 ConcurrentModificationException。
     */
    public synchronized List<ClientRecord> findClients(int uid) {
        List<ClientRecord> res = new ArrayList<>();
        for (ClientRecord clientRecord : clientRecords) {
            if (clientRecord.uid == uid) {
                res.add(clientRecord);
            }
        }
        return res;
    }

    public synchronized ClientRecord findClient(int uid, int pid) {
        for (ClientRecord clientRecord : clientRecords) {
            if (clientRecord.pid == pid && clientRecord.uid == uid) {
                return clientRecord;
            }
        }
        return null;
    }

    public ClientRecord requireClient(int callingUid, int callingPid) {
        return requireClient(callingUid, callingPid, false);
    }

    public ClientRecord requireClient(int callingUid, int callingPid, boolean requiresPermission) {
        ClientRecord clientRecord = findClient(callingUid, callingPid);
        if (clientRecord == null) {
            LOGGER.w("Caller (uid %d, pid %d) is not an attached client", callingUid, callingPid);
            throw new IllegalStateException("Not an attached client");
        }
        if (requiresPermission && !clientRecord.allowed) {
            throw new SecurityException("Caller has no permission");
        }
        return clientRecord;
    }

    public synchronized ClientRecord addClient(int uid, int pid, IShizukuApplication client, String packageName, int apiVersion) {
        ClientRecord clientRecord = new ClientRecord(uid, pid, client, packageName, apiVersion);

        ConfigPackageEntry entry = configManager.find(uid);
        if (entry != null && entry.isAllowed()) {
            clientRecord.allowed = true;
        }

        IBinder binder = client.asBinder();
        // 死亡回调必须和查询/增删用同一把锁；且以记录对象本身为删除目标，
        // 这样旧记录被替换后，它迟到的死亡回调不会误删新记录。
        IBinder.DeathRecipient deathRecipient = () -> {
            synchronized (ClientManager.this) {
                clientRecords.remove(clientRecord);
            }
        };
        try {
            binder.linkToDeath(deathRecipient, 0);
        } catch (RemoteException e) {
            LOGGER.w(e, "addClient: linkToDeath failed");
            return null;
        }

        clientRecords.add(clientRecord);
        return clientRecord;
    }

    /**
     * 为 (uid, pid) 绑定新的 application binder。
     * <p>
     * - 已有记录且 binder 相同：直接复用；
     * - 已有记录但 binder 不同（进程重启后 pid 复用、客户端重新创建 binder）：丢掉旧记录，
     *   建一条携带新 binder 的新记录，并继承旧记录内存态的 allowed（一次性授权不落盘，
     *   重新 attach 不能把它丢了）。旧记录的死亡回调只移除旧对象，不会影响新记录。
     */
    public synchronized ClientRecord attachClient(int uid, int pid, IShizukuApplication client, String packageName, int apiVersion) {
        ClientRecord existing = findClient(uid, pid);
        if (existing != null) {
            IBinder oldBinder = existing.client != null ? existing.client.asBinder() : null;
            IBinder newBinder = client != null ? client.asBinder() : null;
            if (oldBinder != null && oldBinder == newBinder) {
                return existing;
            }
            clientRecords.remove(existing);
        }

        ClientRecord created = addClient(uid, pid, client, packageName, apiVersion);
        if (created != null && existing != null && existing.allowed) {
            created.allowed = true;
        }
        return created;
    }
}
