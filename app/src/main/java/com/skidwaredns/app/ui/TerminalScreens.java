package com.skidwaredns.app.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.tools.TerminalEngine;

/**
 * Fixed terminal: scrollback in a ScrollView, input pinned at the bottom.
 * Not wrapped in an outer ScrollView (that was the Shellwave form).
 */
public final class TerminalScreens {

    private TerminalScreens() {}

    public static View build(final Context ctx, final ConfigureScreens.HostCallbacks host) {
        final SkidConfig cfg = host.getConfig();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiFactory.COLOR_BG);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int pad = UiFactory.dp(ctx, 12);
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(pad, pad, pad, UiFactory.dp(ctx, 6));
        header.addView(UiFactory.backHeader(ctx, "Terminal",
                "Pinned input · local CLI · SSH PTY",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        host.openConfigureSubScreen(ToolScreens.SUB_TOOLS_HUB);
                    }
                }));
        final TextView status = UiFactory.label(ctx,
                TerminalEngine.get().sshLive() ? "PTY connected" : "local  ·  help · ssh user@host",
                12f, UiFactory.COLOR_MUTED, false, false);
        header.addView(status);
        root.addView(header);

        final ScrollView scroller = new ScrollView(ctx);
        scroller.setFillViewport(false);
        scroller.setBackgroundColor(UiFactory.COLOR_INPUT_BG);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scroller.setLayoutParams(scrollLp);

        final TextView out = new TextView(ctx);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextColor(UiFactory.COLOR_EMERALD);
        out.setTextSize(12.5f);
        out.setText(TerminalEngine.get().snapshot());
        int op = UiFactory.dp(ctx, 10);
        out.setPadding(op, op, op, op);
        out.setTextIsSelectable(true);
        scroller.addView(out, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroller);

        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(pad, UiFactory.dp(ctx, 6), pad, pad);
        inputRow.setBackgroundColor(UiFactory.COLOR_SURFACE);

        final EditText input = UiFactory.monoInput(ctx, "", "command or ssh keystrokes", false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setSingleLine(true);
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inLp.rightMargin = UiFactory.dp(ctx, 8);
        input.setLayoutParams(inLp);

        Button send = UiFactory.actionButton(ctx, "Send", UiFactory.COLOR_SKY, UiFactory.COLOR_BG, UiFactory.COLOR_SKY);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        send.setLayoutParams(sLp);

        View.OnClickListener go = new View.OnClickListener() {
            @Override public void onClick(View v) {
                String t = input.getText().toString();
                input.setText("");
                TerminalEngine.get().submit(ctx, cfg, t);
            }
        };
        send.setOnClickListener(go);
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    go.onClick(v);
                    return true;
                }
                return false;
            }
        });

        inputRow.addView(input);
        inputRow.addView(send);
        root.addView(inputRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TerminalEngine.get().setListener(new TerminalEngine.Listener() {
            @Override public void onOutput(String fullBuffer) {
                out.setText(fullBuffer);
                status.setText(TerminalEngine.get().sshLive() ? "PTY connected" : "local  ·  help · ssh user@host");
                scroller.post(new Runnable() {
                    @Override public void run() {
                        scroller.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
        scroller.post(new Runnable() {
            @Override public void run() { scroller.fullScroll(View.FOCUS_DOWN); }
        });
        return root;
    }
}
