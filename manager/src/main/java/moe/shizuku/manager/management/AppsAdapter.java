package moe.shizuku.manager.management;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import rikka.recyclerview.BaseRecyclerViewAdapter;
import rikka.recyclerview.ClassCreatorPool;

/**
 * 统一应用列表：Shizako 与 Dhizuku 两条授权通道的应用合并在同一张表里，
 * 每一行由 [ManagedApp] 携带自己所属的通道徽章。
 */
public class AppsAdapter extends BaseRecyclerViewAdapter<ClassCreatorPool> {

    /**
     * 多选状态回调（F1）：Fragment 据此更新标题与底部操作栏。
     * 选择态维护在适配器里（它知道每一行的绑定状态），Fragment 只读不写。
     */
    public interface Listener {
        void onSelectionChanged();

        void onEnterSelectionMode();

        /** 单应用的 Shizako / Dhizuku 授权状态发生变化，调用方刷新计数与白名单。 */
        void onPermissionChanged();
    }

    private final Context context;
    private List<ManagedApp> fullData = new ArrayList<>();
    private String query = "";

    private boolean selectionMode = false;
    /** 按 item key 记选择（不是 position）：列表刷新/搜索过滤后选择不会串位 */
    private final LinkedHashSet<String> selected = new LinkedHashSet<>();
    private Listener listener;

    public AppsAdapter(Context context) {
        super();
        this.context = context.getApplicationContext();

        getCreatorPool().putRule(ManagedApp.class, AppViewHolder.CREATOR);
        getCreatorPool().putRule(Object.class, EmptyViewHolder.CREATOR);
        setHasStableIds(true);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public long getItemId(int position) {
        Object item = getItemAt(position);
        // Dhizuku-only 行的 PackageInfo 是每次合并时新建的合成对象，不能用它的 identity
        // hash 做稳定 ID，否则每次刷新列表都会换 ID、导致滚动位置跳动；统一按 key 来。
        if (item instanceof ManagedApp) {
            return ((ManagedApp) item).getKey().hashCode();
        }
        return item.hashCode();
    }

    @Override
    public ClassCreatorPool onCreateCreatorPool() {
        return new ClassCreatorPool();
    }

    public void updateData(List<ManagedApp> data) {
        fullData = data != null ? data : new ArrayList<>();
        // 列表数据换了：被卸载/消失的应用从选择集里剔除
        if (!selected.isEmpty()) {
            LinkedHashSet<String> alive = new LinkedHashSet<>();
            for (ManagedApp app : fullData) {
                if (selected.contains(app.getKey())) {
                    alive.add(app.getKey());
                }
            }
            if (alive.size() != selected.size()) {
                selected.clear();
                selected.addAll(alive);
                notifyListener();
            }
        }
        applyFilter();
    }

    public void setQuery(CharSequence q) {
        query = q == null ? "" : q.toString();
        applyFilter();
    }

    private void applyFilter() {
        getItems().clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<ManagedApp> result = new ArrayList<>();
        for (ManagedApp app : fullData) {
            if (q.isEmpty() || matches(app, q)) {
                result.add(app);
            }
        }
        if (result.isEmpty()) {
            getItems().add(new Object());
        } else {
            getItems().addAll(result);
        }
        notifyDataSetChanged();
    }

    private boolean matches(ManagedApp app, String q) {
        if (app.getPackageName() != null
                && app.getPackageName().toLowerCase(Locale.ROOT).contains(q)) {
            return true;
        }
        String label = app.getLabel();
        return label != null && label.toLowerCase(Locale.ROOT).contains(q);
    }

    public boolean hasData() {
        return !fullData.isEmpty();
    }

    // ---------------- 多选（F1） ----------------

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public boolean isSelected(ManagedApp app) {
        return app != null && selected.contains(app.getKey());
    }

    public int selectedCount() {
        return selected.size();
    }

    public void setSelectionMode(boolean enabled) {
        if (selectionMode == enabled) {
            return;
        }
        selectionMode = enabled;
        if (!enabled) {
            selected.clear();
        }
        notifyDataSetChanged();
        notifyListener();
    }

    /** 长按：未进入多选则先进入多选，再切换该行选中态。 */
    public void onItemLongClick(ManagedApp app) {
        if (app == null) {
            return;
        }
        if (!selectionMode) {
            selectionMode = true;
            if (listener != null) {
                listener.onEnterSelectionMode();
            }
        }
        toggleSelection(app);
    }

    public void toggleSelection(ManagedApp app) {
        if (app == null) {
            return;
        }
        String key = app.getKey();
        if (!selected.remove(key)) {
            selected.add(key);
        }
        notifyDataSetChanged();
        notifyListener();
    }

    public void selectAll() {
        for (ManagedApp app : visibleApps()) {
            selected.add(app.getKey());
        }
        notifyDataSetChanged();
        notifyListener();
    }

    public void invertSelection() {
        for (ManagedApp app : visibleApps()) {
            String key = app.getKey();
            if (!selected.remove(key)) {
                selected.add(key);
            }
        }
        notifyDataSetChanged();
        notifyListener();
    }

    public void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
        notifyListener();
    }

    /** 当前可见（经过搜索过滤）的应用。 */
    private List<ManagedApp> visibleApps() {
        List<ManagedApp> out = new ArrayList<>();
        for (Object item : getItems()) {
            if (item instanceof ManagedApp) {
                out.add((ManagedApp) item);
            }
        }
        return out;
    }

    /** 选中项（按列表顺序，批量执行时按界面顺序走）。 */
    public List<ManagedApp> selectedApps() {
        List<ManagedApp> out = new ArrayList<>();
        for (Object item : getItems()) {
            if (item instanceof ManagedApp) {
                ManagedApp app = (ManagedApp) item;
                if (selected.contains(app.getKey())) {
                    out.add(app);
                }
            }
        }
        return out;
    }

    /** 某一行授权状态变化后刷新该行与外部监听（Shizako 计数 / Dhizuku 白名单）。 */
    public void notifyAppChanged(ManagedApp app) {
        notifyDataSetChanged();
        if (listener != null) {
            listener.onPermissionChanged();
        }
    }

    private void notifyListener() {
        if (listener != null) {
            listener.onSelectionChanged();
        }
    }
}
