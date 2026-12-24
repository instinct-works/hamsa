package com.instinctworks.testchat;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A plain chat screen, used only to prove that Hamsa can write into another app's field. */
public class ChatActivity extends Activity {

    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);
        messages = findViewById(R.id.chat_messages);
        scroll = findViewById(R.id.chat_scroll);
        input = findViewById(R.id.chat_input);
        findViewById(R.id.chat_send).setOnClickListener(v -> send());
        add("أهلاً! دي محادثة تجريبية.", false);
    }

    private void send() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) return;
        add(t, true);
        input.setText("");
    }

    private void add(String text, boolean mine) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14f);
        tv.setTextColor(0xFF222222);
        tv.setPadding(24, 16, 24, 16);
        tv.setBackgroundColor(mine ? 0xFFDCF8C6 : 0xFFFFFFFF);
        tv.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 8;
        lp.gravity = mine ? Gravity.START : Gravity.END;
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.75f));
        messages.addView(tv, lp);
        scroll.post(() -> scroll.fullScroll(android.view.View.FOCUS_DOWN));
    }
}
