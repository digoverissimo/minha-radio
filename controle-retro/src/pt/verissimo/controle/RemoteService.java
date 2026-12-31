package pt.verissimo.controle;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.*;
import java.io.*;
import java.security.SecureRandom;
import java.util.*;

/** Mantém o controle disponível em segundo plano. */
public class RemoteService extends Service implements HttpServer.Tv {
    static final int PORT = 8070;
    static volatile RemoteService current;
    static volatile String problem;

    TvLink link;
    private HttpServer http;
    private Mdns mdns;
    private WifiManager.MulticastLock multicast;
    private WifiManager.WifiLock wifi;

    static void launch(Context c) {
        Intent i = new Intent(c, RemoteService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    static String token(Context c) {
        SharedPreferences p = c.getSharedPreferences("controle", MODE_PRIVATE);
        String t = p.getString("token", null);
        if (t == null) {
            StringBuilder b = new StringBuilder();
            SecureRandom r = new SecureRandom();
            for (int i = 0; i < 8; i++) b.append("abcdefghjkmnpqrstuvwxyz23456789".charAt(r.nextInt(31)));
            p.edit().putString("token", t = b.toString()).apply();
        }
        return t;
    }

    @Override public void onCreate() {
        super.onCreate();
        Notification.Builder n;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("controle", "Controle Retro", NotificationManager.IMPORTANCE_MIN));
            n = new Notification.Builder(this, "controle");
        } else n = new Notification.Builder(this);
        startForeground(1, n.setSmallIcon(R.drawable.icon).setContentTitle("Controle Retro ligado").build());
        try {
            WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            multicast = w.createMulticastLock("controle");
            multicast.acquire();
            wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "controle");
            wifi.acquire();
            link = new TvLink(getFilesDir(), getPackageCodePath(), 5555);
            http = new HttpServer(PORT, token(this), link, asset("index.html"), asset("icon.png"), this);
            link.start();
            http.start();
            mdns = new Mdns();
            mdns.start();
            problem = null;
            current = this;
        } catch (Exception e) { problem = String.valueOf(e.getMessage()); stopSelf(); }
    }
    @Override public int onStartCommand(Intent i, int f, int id) { return START_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public void onDestroy() {
        current = null;
        if (http != null) http.stop();
        if (link != null) link.stop();
        if (mdns != null) mdns.stop();
        if (multicast != null && multicast.isHeld()) multicast.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        super.onDestroy();
    }
    private byte[] asset(String name) throws IOException { try (InputStream in = getAssets().open(name)) { return Io.readAll(in); } }

    // Apps instalados na TV
    @Override public String component(String pkg) {
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        return i == null || i.getComponent() == null ? null : i.getComponent().flattenToString();
    }
    @Override public boolean on() { return ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive(); }
    private AudioManager audio() { return (AudioManager) getSystemService(AUDIO_SERVICE); }
    @Override public int[] volume() {
        return new int[]{audio().getStreamVolume(AudioManager.STREAM_MUSIC), audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC)};
    }
    @Override public boolean muted() { return audio().isStreamMute(AudioManager.STREAM_MUSIC); }
    @Override public String apps() {
        PackageManager pm = getPackageManager();
        TreeMap<String, String> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String p = r.activityInfo.packageName;
            if (!p.equals(getPackageName())) found.put(r.loadLabel(pm) + "\u0000" + p, p);
        }
        StringBuilder b = new StringBuilder("[");
        for (Map.Entry<String, String> e : found.entrySet()) {
            if (b.length() > 1) b.append(',');
            b.append("{\"id\":").append(HttpServer.quote(e.getValue())).append(",\"name\":")
                    .append(HttpServer.quote(e.getKey().substring(0, e.getKey().indexOf('\u0000')))).append('}');
        }
        return b.append(']').toString();
    }
    @Override public byte[] icon(String pkg) {
        try {
            Drawable d = getPackageManager().getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 128, 128);
            d.draw(new Canvas(b));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            return o.toByteArray();
        } catch (PackageManager.NameNotFoundException e) { return null; }
    }
}
