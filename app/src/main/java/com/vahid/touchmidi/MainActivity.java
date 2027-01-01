package com.vahid.touchmidi;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.midi.*;
import android.os.*;
import android.view.*;
import android.graphics.Typeface;
import android.widget.*;

public class MainActivity extends Activity {
    private MidiManager midi;
    private MidiDevice device;
    private MidiInputPort port;
    private TextView status;
    private boolean opening;
    private int channel = 0, breathCc = 11;
    private boolean vibAuto = false;
    private Pad pad;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        status = new TextView(this);
        status.setTextDirection(View.TEXT_DIRECTION_RTL);
        status.setText("USB را روی حالت MIDI بگذارید");
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        final Button ch = new Button(this);
        ch.setText("CH 1");
        ch.setOnClickListener(v -> { reset(); send(0xB0, 1, 0); channel = (channel + 1) % 16; ch.setText("CH " + (channel + 1)); pad.sendVib(); });
        bar.addView(ch);
        final Button cc = new Button(this);
        cc.setText("EXPRESSION CC11");
        cc.setOnClickListener(v -> { reset(); breathCc = breathCc == 2 ? 11 : 2; cc.setText("EXPRESSION CC" + breathCc); });
        bar.addView(cc);
        final Button va = new Button(this);
        va.setText("VIB AUTO 0: OFF");
        va.setOnClickListener(v -> { vibAuto = !vibAuto; va.setText("VIB AUTO 0: " + (vibAuto ? "ON" : "OFF")); if (vibAuto) pad.zeroVib(); });
        bar.addView(va);
        bar.setPadding(24, 12, 24, 12);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF171D24);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.icon);
        bar.addView(logo, 0, new LinearLayout.LayoutParams(100, 100));
        TextView title = new TextView(this);
        title.setText("  VAHID CONTROLLER   ");
        title.setTextColor(0xFFFFC21A);
        title.setTextSize(16);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        bar.addView(title, 1);
        status.setTextColor(0xFF9AA8B8);
        for (Button x : new Button[]{ch, cc, va}) style(x);
        root.setBackgroundColor(0xFF0B0F13);
        root.addView(bar);
        pad = new Pad(this);
        root.addView(pad, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        midi = (MidiManager) getSystemService(Context.MIDI_SERVICE);
        if (midi == null) { status.setText("این گوشی MIDI ندارد"); return; }
        midi.registerDeviceCallback(new MidiManager.DeviceCallback() {
            @Override public void onDeviceAdded(MidiDeviceInfo i) { connect(i); }
            @Override public void onDeviceRemoved(MidiDeviceInfo i) {
                if (device != null && device.getInfo().getId() == i.getId()) close();
            }
        }, handler);
        for (MidiDeviceInfo i : midi.getDevices()) connect(i);
    }

    private void style(Button b) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF232C36);
        g.setCornerRadius(18);
        g.setStroke(2, 0xFFFFC21A);
        b.setBackground(g);
        b.setTextColor(0xFFFFFFFF);
        b.setPadding(28, 0, 28, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, 96);
        lp.leftMargin = 14;
        b.setLayoutParams(lp);
    }

    private void connect(MidiDeviceInfo info) {
        if (opening || port != null || info.getType() != MidiDeviceInfo.TYPE_USB || info.getInputPortCount() == 0) return;
        opening = true;
        midi.openDevice(info, d -> {
            opening = false;
            if (d == null) return;
            device = d;
            port = d.openInputPort(0);
            status.setText(port == null ? "پورت MIDI باز نشد" : "متصل شد ✓");
            pad.sendVib();
        }, handler);
    }

    private void close() {
        try { if (device != null) device.close(); } catch (Exception ignored) { }
        device = null; port = null;
        status.setText("قطع شد");
    }

    private void send(int type, int d1, int d2) {
        if (port == null) return;
        try { port.send(new byte[]{(byte) (type | channel), (byte) d1, (byte) d2}, 0, 3); }
        catch (Exception e) { close(); }
    }

    private void bend(int v) { send(0xE0, v & 127, v >> 7); }
    private void reset() { bend(8192); send(0xB0, breathCc, 0); }

    @Override protected void onPause() { reset(); super.onPause(); }
    @Override protected void onDestroy() { close(); super.onDestroy(); }

    /** Left 75%: Y = expression, X = pitch bend outside the middle zone. Right 25%: Y = vibrato. */
    class Pad extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final float ZONE = 0.38f, M = 20;

        private void box(Canvas c, float l, float t, float rt, float b, int fill, int line) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawRoundRect(l, t, rt, b, 28, 28, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(line);
            c.drawRoundRect(l, t, rt, b, 28, 28, p);
            p.setStyle(Paint.Style.FILL);
        }

        private void label(Canvas c, String t, float x, float y, float size, int color) {
            p.setColor(color);
            p.setTextSize(size);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            c.drawText(t, x, y, p);
        }
        private int padId = -1, vibId = -1;
        private float pitch = 0, breath = 0, vib = 0;

        Pad(Context c) { super(c); }

        void sendVib() { send(0xB0, 1, Math.round(vib * 127)); }
        void zeroVib() { if (vibId < 0) { vib = 0; sendVib(); invalidate(); } }

        private float clamp(float v) { return Math.max(0, Math.min(1, v)); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked(), i = e.getActionIndex(), id = e.getPointerId(i);
            float split = getWidth() * 0.75f;
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (e.getX(i) < split) { if (padId < 0) padId = id; }
                else if (vibId < 0) vibId = id;
            }
            for (int k = 0; k < e.getPointerCount(); k++) {
                float y = clamp((getHeight() - M - e.getY(k)) / (getHeight() - 2 * M));
                if (e.getPointerId(k) == padId) {
                    // middle zone: expression only, no pitch bend
                    float x = clamp(e.getX(k) / split) * 2 - 1;
                    pitch = Math.abs(x) <= ZONE ? 0 : Math.signum(x) * (Math.abs(x) - ZONE) / (1 - ZONE);
                    breath = y;
                    bend(Math.min(16383, 8192 + Math.round(pitch * 8192)));
                    send(0xB0, breathCc, Math.round(breath * 127));
                } else if (e.getPointerId(k) == vibId) {
                    vib = y;
                    send(0xB0, 1, Math.round(vib * 127));
                }
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
                boolean all = action == MotionEvent.ACTION_CANCEL;
                if (all || id == padId) { padId = -1; pitch = 0; breath = 0; bend(8192); send(0xB0, breathCc, 0); }
                if (all || id == vibId) { vibId = -1; if (vibAuto) { vib = 0; sendVib(); } }
            }
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), split = w * 0.75f;
            float zl = split * (1 - ZONE) / 2, zr = split * (1 + ZONE) / 2;
            float top = M, bot = h - M, span = bot - top, t = h * 0.055f;
            c.drawColor(0xFF0B0F13);

            box(c, M, top, zl - 8, bot, 0xFF141A21, 0xFF2C3846);
            box(c, zr + 8, top, split - 8, bot, 0xFF141A21, 0xFF2C3846);
            box(c, zl, top, zr, bot, 0xFF1D1C17, 0xFFFFC21A);
            box(c, split + 8, top, w - M, bot, 0xFF19151F, 0xFF9B6BD6);

            if (breath > 0) box(c, zl + 12, bot - span * breath, zr - 12, bot, 0x66FFC21A, 0xFFFFC21A);
            if (vib > 0) box(c, split + 20, bot - span * vib, w - M - 12, bot, 0x809B6BD6, 0xFFB98CF0);

            p.setColor(0x22FFFFFF);
            p.setStrokeWidth(2);
            for (int n = 1; n < 10; n++) {
                float y = bot - span * n / 10;
                c.drawLine(zl + 24, y, zl + 60, y, p);
                c.drawLine(zr - 60, y, zr - 24, y, p);
            }

            label(c, "EXPRESSION", split / 2, h * 0.11f, t, 0xFFFFC21A);
            label(c, Math.round(breath * 127) + "", split / 2, h * 0.21f, t * 1.6f, 0xFFFFFFFF);
            label(c, "\u25C0  PITCH", zl / 2, h * 0.5f, t, 0xFF8FA3B8);
            label(c, "PITCH  \u25B6", (zr + split) / 2, h * 0.5f, t, 0xFF8FA3B8);
            label(c, "VIBRATO", (split + w) / 2, h * 0.11f, t, 0xFFB98CF0);
            label(c, Math.round(vib * 100) + "%", (split + w) / 2, h * 0.21f, t * 1.6f, 0xFFFFFFFF);

            if (padId >= 0) {
                float x = split * (pitch == 0 ? 0.5f : (Math.signum(pitch) * (ZONE + Math.abs(pitch) * (1 - ZONE)) + 1) / 2);
                p.setColor(0x5533DDAA);
                c.drawCircle(x, bot - span * breath, h * 0.085f, p);
                p.setColor(0xFF33DDAA);
                c.drawCircle(x, bot - span * breath, h * 0.045f, p);
            }
        }
    }
}
