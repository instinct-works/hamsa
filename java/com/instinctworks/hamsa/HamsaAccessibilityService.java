package com.instinctworks.hamsa;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import java.util.List;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * The only way text leaves Hamsa and reaches another app, and the only way Hamsa reads what is
 * already in another app's field. Hamsa has no network permission at all, so this service cannot
 * send anything anywhere; it only fills the field that the person is already looking at.
 */
public class HamsaAccessibilityService extends AccessibilityService {

    private static HamsaAccessibilityService instance;

    private AccessibilityNodeInfo lastExternalEditable;
    private String lastExternalPackage = "";

    public static boolean isRunning() {
        return instance != null;
    }

    public static HamsaAccessibilityService get() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        recycleLast();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        recycleLast();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        CharSequence p = event.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        if (pkg.equals(getPackageName())) return;

        AccessibilityNodeInfo source = null;
        try {
            source = event.getSource();
        } catch (Throwable ignored) {
        }
        if (isEditable(source)) {
            remember(source, pkg);
            return;
        }
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED
                || type == AccessibilityEvent.TYPE_VIEW_CLICKED
                || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            captureFocus(pkg);
        }
    }

    /** Remembers the last editable field that belonged to another app. */
    private void captureFocus(String pkg) {
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
        } catch (Throwable ignored) {
        }
        if (root == null) return;
        AccessibilityNodeInfo focused = null;
        try {
            focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        } catch (Throwable ignored) {
        }
        if (isEditable(focused)) remember(focused, pkg);
    }

    private void remember(AccessibilityNodeInfo node, String pkg) {
        if (node == null) return;
        try {
            recycleLast();
            lastExternalEditable = AccessibilityNodeInfo.obtain(node);
            lastExternalPackage = pkg;
        } catch (Throwable ignored) {
        }
    }

    private void recycleLast() {
        if (lastExternalEditable != null) {
            try {
                lastExternalEditable.recycle();
            } catch (Throwable ignored) {
            }
            lastExternalEditable = null;
        }
        lastExternalPackage = "";
    }

    private boolean isEditable(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            if (!node.isEditable()) return false;
            CharSequence pkg = node.getPackageName();
            return pkg == null || !pkg.toString().equals(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private AccessibilityNodeInfo target() {
        AccessibilityNodeInfo inWindow = findInOtherWindows();
        if (inWindow != null) return inWindow;
        if (lastExternalEditable != null) {
            try {
                lastExternalEditable.refresh();
            } catch (Throwable ignored) {
            }
            try {
                if (lastExternalEditable.isEditable()
                        && !lastExternalPackage.equals(getPackageName())) {
                    return lastExternalEditable;
                }
            } catch (Throwable ignored) {
            }
        }
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
        } catch (Throwable ignored) {
        }
        if (root != null) {
            AccessibilityNodeInfo focused = null;
            try {
                focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            } catch (Throwable ignored) {
            }
            if (isEditable(focused)) return focused;
        }
        return null;
    }

    /**
     * Looks through the other apps' windows for an editable field. This works even while Hamsa's
     * own panel holds the focus, which is exactly the case when he presses the seal button.
     */
    private AccessibilityNodeInfo findInOtherWindows() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return null;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                CharSequence pkg = root.getPackageName();
                if (pkg == null || pkg.toString().equals(getPackageName())) continue;
                AccessibilityNodeInfo focused = null;
                try {
                    focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                } catch (Throwable ignored) {
                }
                if (isEditable(focused)) {
                    remember(focused, pkg.toString());
                    return focused;
                }
                AccessibilityNodeInfo first = firstEditable(root, 0);
                if (first != null) {
                    remember(first, pkg.toString());
                    return first;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private AccessibilityNodeInfo firstEditable(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 14) return null;
        try {
            if (node.isEditable() && node.isVisibleToUser()) return node;
            int n = node.getChildCount();
            for (int i = 0; i < n; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child == null) continue;
                AccessibilityNodeInfo hit = firstEditable(child, depth + 1);
                if (hit != null) return hit;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Name of the app the last remembered field belongs to, for the overlay's status line. */
    public String targetPackage() {
        return lastExternalPackage == null ? "" : lastExternalPackage;
    }

    /** True when a field in another app is available to fill. */
    public boolean hasTarget() {
        return target() != null;
    }

    /** Replaces the text of the other app's focused field. Returns true when the field accepted it. */
    public boolean insertText(String text) {
        AccessibilityNodeInfo node = target();
        if (node == null || text == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = false;
        try {
            ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        } catch (Throwable ignored) {
        }
        if (!ok) {
            try {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            } catch (Throwable ignored) {
            }
        }
        return ok;
    }

    /** Reads the other app's focused field, so a scrambled message can be read back in place. */
    public String readTarget() {
        AccessibilityNodeInfo node = target();
        if (node == null) return null;
        try {
            CharSequence t = node.getText();
            return t == null ? null : t.toString();
        } catch (Throwable t) {
            return null;
        }
    }
}
