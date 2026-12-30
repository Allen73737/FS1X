package dev.fs1x.probe;

import android.app.Activity;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * FS1 X Probe: connects to an already paired FS1 Pro and asks for its battery level.
 * It can send exactly one message to the watch (BATTERY_QUESTION). It never binds,
 * changes settings, or touches the Realtek update service.
 */
public class MainActivity extends Activity {
    static final String NAME_PREFIX = "FT_38086";
    static final String BATTERY_QUESTION = "AT+GBS?";
    static final UUID MAIN = UUID.fromString("c2e6ffb0-e966-1000-8000-bef9c223df6a");
    static final UUID TO_WATCH = UUID.fromString("c2e6ffb3-e966-1000-8000-bef9c223df6a");
    static final UUID FROM_WATCH = UUID.fromString("c2e6ffb4-e966-1000-8000-bef9c223df6a");
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final UUID INFO = UUID.fromString("0000d0ff-3c17-d293-8e48-14fe2e4da212");
    static final UUID INFO_CHIP = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb");
    static final String CONNECT = "android.permission.BLUETOOTH_CONNECT";

    final Handler ui = new Handler(Looper.getMainLooper());
    BluetoothGatt gatt;
    boolean ready, asked, answered;
    TextView big, status, log;
    Button main, ask;
    final Runnable timeout = new Runnable() { public void run() {
        if (!ready) { say("The watch did not finish connecting."); close(); idle("Couldn’t connect. Force stop Fastrack Smart World, then try again."); }
    }};
    final Runnable noAnswer = new Runnable() { public void run() {
        if (!answered) { say("No answer to " + BATTERY_QUESTION + " after 8 seconds."); status.setText("Connected, but the watch didn’t answer. Send me the log."); ask.setEnabled(gatt != null && ready); }
    }};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF0B2325); getWindow().setNavigationBarColor(0xFF0B2325);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); v.setBackgroundColor(0xFF0B2325);
        int p = dp(22); v.setPadding(p, dp(28), p, p);
        v.addView(text("FS1 X Probe", 24, Color.WHITE));
        big = text("--", 84, 0xFFFFE9D6); big.setGravity(Gravity.CENTER); big.setPadding(0, dp(18), 0, 0); v.addView(big);
        status = text("Force stop Fastrack Smart World first, then tap Connect.", 17, 0xFFD3E8E7); status.setGravity(Gravity.CENTER); status.setPadding(0, dp(4), 0, dp(18)); v.addView(status);
        main = button("Connect", 0xFFFFE9D6, 0xFF0B2325); v.addView(main);
        ask = button("Ask for battery", 0xFF1B565A, Color.WHITE); ask.setEnabled(false); v.addView(ask);
        log = text("", 13, 0xFFBCD9D8); log.setTypeface(android.graphics.Typeface.MONOSPACE); log.setTextIsSelectable(true);
        ScrollView s = new ScrollView(this); s.addView(log);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1); lp.topMargin = dp(14); v.addView(s, lp);
        Button share = button("Share log", 0xFF123F43, Color.WHITE); v.addView(share);
        setContentView(v);
        main.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { if (gatt != null) { say("Disconnected by you."); close(); idle("Disconnected."); } else begin(); } });
        ask.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { askBattery(); } });
        share.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "FS1 X Probe 0.2, Android " + Build.VERSION.RELEASE + ", " + Build.MODEL + "\n" + log.getText());
            startActivity(Intent.createChooser(i, "Share log")); } });
    }

    void begin() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(CONNECT) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{CONNECT}, 1); return; }
        try {
            BluetoothManager m = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter a = m == null ? null : m.getAdapter();
            if (a == null || !a.isEnabled()) { status.setText("Turn on Bluetooth, then try again."); return; }
            BluetoothDevice d = null;
            for (BluetoothDevice x : a.getBondedDevices()) if (x.getName() != null && x.getName().startsWith(NAME_PREFIX)) {
                d = x; if (x.getType() != BluetoothDevice.DEVICE_TYPE_CLASSIC) break;
            }
            if (d == null) { status.setText("No paired FS1 Pro found. Pair it in Fastrack Smart World first."); say("No paired device named " + NAME_PREFIX + "."); return; }
            ready = asked = answered = false; big.setText("--"); main.setText("Cancel"); status.setText("Connecting…"); say("Connecting to paired FS1 Pro, Bluetooth type " + d.getType() + ".");
            gatt = d.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) { idle("Android refused the connection. Try again."); return; }
            ui.postDelayed(timeout, 25000);
        } catch (SecurityException e) { say("Permission problem: " + e.getMessage()); idle("Allow Nearby devices for this app in phone settings."); }
    }

    @Override public void onRequestPermissionsResult(int c, String[] n, int[] r) {
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) begin(); else status.setText("The app needs Nearby devices permission to reach your watch.");
    }

    final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(final BluetoothGatt g, final int st, final int now) { on(g, new Runnable() { public void run() {
            if (now == BluetoothProfile.STATE_CONNECTED) { say("Connected, status " + st + "."); if (!g.requestMtu(247)) g.discoverServices(); }
            else if (now == BluetoothProfile.STATE_DISCONNECTED) { say("Link closed, status " + st + "."); close(); idle(answered ? "Done. The watch closed the link." : "The watch disconnected (code " + st + ")."); }
        }}); }
        @Override public void onMtuChanged(final BluetoothGatt g, final int mtu, final int st) { on(g, new Runnable() { public void run() { say("Packet size " + mtu + ", status " + st + "."); if (!ready) g.discoverServices(); } }); }
        @Override public void onServicesDiscovered(final BluetoothGatt g, final int st) { on(g, new Runnable() { public void run() {
            say("Found " + g.getServices().size() + " services, status " + st + ".");
            BluetoothGattCharacteristic c = find(g, MAIN, FROM_WATCH);
            if (c == null || find(g, MAIN, TO_WATCH) == null) { say("Main watch service is missing."); close(); idle("This watch doesn’t have the expected service."); return; }
            BluetoothGattDescriptor d = c.getDescriptor(CCCD);
            g.setCharacteristicNotification(c, true);
            if (d == null) { readChip(g); return; }
            d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            if (!g.writeDescriptor(d)) { say("Could not turn on replies."); readChip(g); }
        }}); }
        @Override public void onDescriptorWrite(final BluetoothGatt g, BluetoothGattDescriptor d, final int st) { on(g, new Runnable() { public void run() { say("Listening for replies, status " + st + "."); readChip(g); } }); }
        @Override public void onCharacteristicRead(final BluetoothGatt g, BluetoothGattCharacteristic c, final int st) { final byte[] v = copy(c.getValue()); on(g, new Runnable() { public void run() { say("Chip info: " + hex(v) + ", status " + st + "."); becomeReady(); } }); }
        @Override public void onCharacteristicWrite(final BluetoothGatt g, BluetoothGattCharacteristic c, final int st) { on(g, new Runnable() { public void run() { say("Question delivered, status " + st + "."); } }); }
        @Override public void onCharacteristicChanged(final BluetoothGatt g, BluetoothGattCharacteristic c) { final byte[] v = copy(c.getValue()); on(g, new Runnable() { public void run() { heard(v); } }); }
    };

    void readChip(BluetoothGatt g) { BluetoothGattCharacteristic c = find(g, INFO, INFO_CHIP); if (c == null || !g.readCharacteristic(c)) becomeReady(); }
    void becomeReady() { if (ready) return; ready = true; ui.removeCallbacks(timeout); main.setText("Disconnect"); ask.setEnabled(true); status.setText("Connected. Now tap Ask for battery."); say("Ready."); }

    void askBattery() {
        if (gatt == null || !ready) return;
        BluetoothGattCharacteristic c = find(gatt, MAIN, TO_WATCH); if (c == null) return;
        c.setValue((BATTERY_QUESTION + "\0").getBytes(StandardCharsets.US_ASCII));
        c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        answered = false; asked = true; ask.setEnabled(false); status.setText("Asking…"); say("Sent: " + BATTERY_QUESTION);
        if (!gatt.writeCharacteristic(c)) { say("Android could not send it."); ask.setEnabled(true); status.setText("Couldn’t send. Try again."); return; }
        ui.removeCallbacks(noAnswer); ui.postDelayed(noAnswer, 8000);
    }

    void heard(byte[] v) {
        String t = new String(v, StandardCharsets.US_ASCII).replace("\0", "").trim();
        boolean plain = t.matches("[\\x20-\\x7E\\r\\n]+");
        say("Watch: " + (plain ? t : hex(v)));
        int pc = batteryOf(t);
        if (pc >= 0) { answered = true; ui.removeCallbacks(noAnswer); big.setText(pc + "%"); ask.setEnabled(true); status.setText("It works! That came straight from your watch."); }
    }

    /** "AT+GBS:86,0" gives 86; anything else gives -1. */
    static int batteryOf(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("AT\\+GBS:(\\d{1,3})(?:,.*)?", java.util.regex.Pattern.DOTALL).matcher(t);
        if (!m.matches()) return -1; int n = Integer.parseInt(m.group(1)); return n <= 100 ? n : -1;
    }

    /** Runs on the screen thread, and drops events from a connection that is already closed. */
    void on(final BluetoothGatt g, final Runnable r) { ui.post(new Runnable() { public void run() { if (g != gatt) return; try { r.run(); } catch (SecurityException e) { say("Permission problem: " + e.getMessage()); close(); idle("Allow Nearby devices for this app in phone settings."); } } }); }
    static BluetoothGattCharacteristic find(BluetoothGatt g, UUID s, UUID c) { BluetoothGattService x = g.getService(s); return x == null ? null : x.getCharacteristic(c); }
    static byte[] copy(byte[] v) { return v == null ? new byte[0] : v.clone(); }
    static String hex(byte[] v) { StringBuilder s = new StringBuilder(); for (byte b : v) s.append(String.format("%02X ", b)); return s.toString().trim(); }
    void close() { ui.removeCallbacks(timeout); ui.removeCallbacks(noAnswer); BluetoothGatt g = gatt; gatt = null; ready = false; if (g != null) try { g.disconnect(); g.close(); } catch (SecurityException ignored) { } }
    void idle(String t) { ask.setEnabled(false); main.setText("Connect"); status.setText(t); }
    void say(String t) { log.append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + t + "\n"); }
    @Override protected void onDestroy() { close(); super.onDestroy(); }

    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    TextView text(String t, int size, int colour) { TextView v = new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(colour); return v; }
    Button button(String t, int bg, int fg) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(17); b.setStateListAnimator(null);
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{0xFF6F8F90, fg}));
        GradientDrawable d = new GradientDrawable(); d.setColor(bg); d.setCornerRadius(dp(26)); b.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52)); lp.topMargin = dp(10); b.setLayoutParams(lp); return b;
    }
}
