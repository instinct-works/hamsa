package com.instinctworks.hamsa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.IBinder;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The floating part of Hamsa: a small bubble over any app, and a chat-shaped panel with a writing
 * box. What he types stays plain on the panel; what goes into the other app's field is the sealed
 * form. In read mode the same box takes a sealed message and shows the real words.
 */
public class OverlayService extends Service {

    public static final String ACTION_SHOW = "com.instinctworks.hamsa.SHOW";
    public static final String ACTION_HIDE = "com.instinctworks.hamsa.HIDE";
    private static final int NOTIF_ID = 4711;
    private static final String CHANNEL = "hamsa_alive";
    private static final int MODE_WRITE = 0;
    private static final int MODE_READ = 1;

    private static boolean active;

    public static boolean isActive() {
        return active;
    }

    private WindowManager wm;
    private View bubble;
    private WindowManager.LayoutParams bubbleParams;
    private View panel;
    private WindowManager.LayoutParams panelParams;
    private LinearLayout messages;
    private MaxHeightScrollView scroll;
    private EditText input;
    private TextView btnAction;
    private TextView statusLine;
    private TextView emptyHint;
    private TextView tabWrite;
    private TextView tabRead;
    private TextView btnFromField;

    private int mode = MODE_WRITE;
    private String key = "";

    @Override
    public void onCreate() {
        super.onCreate();
        active = true;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        key = KeyVault.load(this);
        startInForeground();
        showBubble();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_HIDE.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (bubble == null) showBubble();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        active = false;
        removePanel();
        if (bubble != null && bubble.getParent() != null) {
            try {
                wm.removeView(bubble);
            } catch (Throwable ignored) {
            }
        }
        bubble = null;
        super.onDestroy();
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.notif_channel),
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(getString(R.string.notif_text))
                .setOngoing(true)
                .setContentIntent(open)
                .build();
        startForeground(NOTIF_ID, n);
    }

    // ---------------------------------------------------------------- bubble

    private void showBubble() {
        if (bubble != null) return;
        bubble = LayoutInflater.from(new android.view.ContextThemeWrapper(this, R.style.HamsaTheme))
                .inflate(R.layout.overlay_bubble, null);
        // A window ignores the root view's own layout size, so the bubble window is sized here.
        int bubbleSize = dp(54);
        bubbleParams = new WindowManager.LayoutParams(
                bubbleSize,
                bubbleSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.LEFT;
        bubbleParams.x = dp(8);
        bubbleParams.y = (int) (screenHeight() * 0.42f);
        bubble.setOnTouchListener(new DragTouch());
        try {
            wm.addView(bubble, bubbleParams);
        } catch (Throwable ignored) {
        }
    }

    private final class DragTouch implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;
        private boolean moved;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = bubbleParams.x;
                    startY = bubbleParams.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = (int) (e.getRawX() - downX);
                    int dy = (int) (e.getRawY() - downY);
                    if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) moved = true;
                    bubbleParams.x = startX + dx;
                    bubbleParams.y = startY + dy;
                    try {
                        wm.updateViewLayout(bubble, bubbleParams);
                    } catch (Throwable ignored) {
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) togglePanel();
                    return true;
                default:
                    return false;
            }
        }
    }

    // ---------------------------------------------------------------- panel

    private void togglePanel() {
        if (panel != null) {
            removePanel();
        } else {
            openPanel();
        }
    }

    private void openPanel() {
        if (panel != null) return;
        LayoutInflater inflater = LayoutInflater.from(new android.view.ContextThemeWrapper(this, R.style.HamsaTheme));
        panel = inflater.inflate(R.layout.overlay_panel, null);

        messages = panel.findViewById(R.id.messages);
        scroll = panel.findViewById(R.id.messages_scroll);
        input = panel.findViewById(R.id.input);
        btnAction = panel.findViewById(R.id.btn_action);
        statusLine = panel.findViewById(R.id.status_line);
        emptyHint = panel.findViewById(R.id.empty_hint);
        tabWrite = panel.findViewById(R.id.tab_write);
        tabRead = panel.findViewById(R.id.tab_read);
        btnFromField = panel.findViewById(R.id.btn_from_field);

        scroll.setMaxHeightPx(dp(190));

        int width = Math.min(dp(370), screenWidth() - dp(20));
        panelParams = new WindowManager.LayoutParams(
                width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        panelParams.y = dp(48);
        panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        panel.findViewById(R.id.btn_minimize).setOnClickListener(v -> removePanel());
        panel.findViewById(R.id.btn_close).setOnClickListener(v -> stopSelf());
        tabWrite.setOnClickListener(v -> setMode(MODE_WRITE));
        tabRead.setOnClickListener(v -> setMode(MODE_READ));
        btnAction.setOnClickListener(v -> {
            if (mode == MODE_WRITE) sendSealed();
            else openSealed();
        });
        btnFromField.setOnClickListener(v -> takeFromField());
        panel.findViewById(R.id.panel_header).setOnTouchListener(new PanelDragTouch());

        setMode(MODE_WRITE);
        if (key == null || key.isEmpty()) {
            setStatus(getString(R.string.status_no_key));
        } else {
            setStatus("");
        }

        try {
            wm.addView(panel, panelParams);
        } catch (Throwable t) {
            panel = null;
            return;
        }
        // ready to write: put the cursor in the box and bring the keyboard up
        input.requestFocus();
        input.post(() -> {
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable ignored) {
            }
        });
    }

    private final class PanelDragTouch implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = panelParams.x;
                    startY = panelParams.y;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    panelParams.x = startX + (int) (e.getRawX() - downX);
                    panelParams.y = startY + (int) (e.getRawY() - downY);
                    try {
                        wm.updateViewLayout(panel, panelParams);
                    } catch (Throwable ignored) {
                    }
                    return true;
                default:
                    return false;
            }
        }
    }

    private void removePanel() {
        if (panel == null) return;
        hideKeyboard();
        try {
            wm.removeView(panel);
        } catch (Throwable ignored) {
        }
        panel = null;
        messages = null;
        scroll = null;
        input = null;
        btnAction = null;
        statusLine = null;
        emptyHint = null;
        tabWrite = null;
        tabRead = null;
        btnFromField = null;
    }

    private void setMode(int m) {
        mode = m;
        if (panel == null) return;
        boolean write = m == MODE_WRITE;
        tabWrite.setTextColor(colorOf(write ? R.color.ink : R.color.muted));
        tabRead.setTextColor(colorOf(write ? R.color.muted : R.color.ink));
        tabWrite.setBackgroundResource(write ? R.drawable.bg_tab_on : 0);
        tabRead.setBackgroundResource(write ? 0 : R.drawable.bg_tab_on);
        btnAction.setText(write ? R.string.action_encrypt : R.string.action_decrypt);
        input.setHint(write ? R.string.hint_write : R.string.hint_read);
        if (write) {
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        }
        input.setTextDirection(write ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        input.setText("");
        btnFromField.setVisibility(write ? View.GONE : View.VISIBLE);
        setStatus("");
    }

    // ---------------------------------------------------------------- actions

    private void sendSealed() {
        if (input == null) return;
        String plain = input.getText().toString().trim();
        if (plain.isEmpty()) {
            setStatus(getString(R.string.status_nothing));
            return;
        }
        if (key == null || key.isEmpty()) {
            setStatus(getString(R.string.status_no_key));
            return;
        }
        String wire;
        try {
            wire = HamsaCrypto.encrypt(plain, key);
        } catch (Throwable t) {
            setStatus(getString(R.string.status_crypto_fail));
            return;
        }
        addBubble(plain, true, true);
        input.setText("");

        HamsaAccessibilityService svc = HamsaAccessibilityService.get();
        boolean ok = false;
        if (svc != null) {
            try {
                ok = svc.insertText(wire);
            } catch (Throwable ignored) {
            }
        }
        if (ok) {
            setStatus(getString(R.string.status_placed));
        } else if (svc == null) {
            addBubble(wire, false, true);
            setStatus(getString(R.string.status_no_service));
        } else {
            addBubble(wire, false, true);
            setStatus(getString(R.string.status_no_field));
        }
    }

    private void openSealed() {
        if (input == null) return;
        String wire = input.getText().toString().trim();
        if (wire.isEmpty()) {
            setStatus(getString(R.string.status_paste_first));
            return;
        }
        if (key == null || key.isEmpty()) {
            setStatus(getString(R.string.status_no_key));
            return;
        }
        try {
            String plain = HamsaCrypto.decrypt(wire, key);
            addBubble(plain, false, true);
            input.setText("");
            setStatus(getString(R.string.status_opened));
        } catch (Throwable t) {
            setStatus(getString(R.string.status_wrong_key));
        }
    }

    private void takeFromField() {
        HamsaAccessibilityService svc = HamsaAccessibilityService.get();
        if (svc == null) {
            setStatus(getString(R.string.status_no_service));
            return;
        }
        String t = svc.readTarget();
        if (t == null || t.trim().isEmpty()) {
            setStatus(getString(R.string.status_no_field));
            return;
        }
        if (input != null) input.setText(t.trim());
        openSealed();
    }

    private void setStatus(String s) {
        if (statusLine == null) return;
        if (s == null || s.isEmpty()) {
            statusLine.setVisibility(View.GONE);
        } else {
            statusLine.setVisibility(View.VISIBLE);
            statusLine.setText(s);
        }
    }

    private void addBubble(String text, boolean outgoing, boolean selectable) {
        if (messages == null) return;
        emptyHint.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);

        TextView tv = new TextView(new android.view.ContextThemeWrapper(this, R.style.HamsaTheme));
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTextColor(colorOf(R.color.ink));
        tv.setTypeface(Typeface.create(getResources().getFont(outgoing ? R.font.plex_medium : R.font.plex_regular), Typeface.NORMAL));
        tv.setLineSpacing(dp(2), 1f);
        tv.setBackgroundResource(outgoing ? R.drawable.bg_bubble_out : R.drawable.bg_bubble_in);
        int p = dp(11);
        tv.setPadding(p, dp(8), p, dp(8));
        tv.setTextDirection(outgoing ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        if (selectable) tv.setTextIsSelectable(true);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        lp.gravity = outgoing ? Gravity.START : Gravity.END;
        int max = Math.min(dp(280), screenWidth() - dp(70));
        tv.setMaxWidth(max);
        messages.addView(tv, lp);

        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------------------------------------------------------------- helpers

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private int screenWidth() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int screenHeight() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private int colorOf(int id) {
        return getResources().getColor(id, null);
    }

    private void hideKeyboard() {
        if (input == null) return;
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, OverlayService.class);
        i.setAction(ACTION_SHOW);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, OverlayService.class));
    }
}
