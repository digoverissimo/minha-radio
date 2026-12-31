package pt.verissimo.controle;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.net.InetAddress;

/** Ecrã na TV: o QR para abrir o controle no iPhone e o estado da ligação. */
public class MainActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView address, status;
    private Button setup;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        RemoteService.launch(this);
        String path = ":" + RemoteService.PORT + "/r/" + RemoteService.token(this) + "/";
        boolean[][] q = Qr.encode("http://" + Mdns.HOST + ".local" + path);
        int n = Qr.N + 8;
        Bitmap bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        for (int y = 0; y < Qr.N; y++) for (int x = 0; x < Qr.N; x++) if (q[y][x]) bmp.setPixel(x + 4, y + 4, Color.BLACK);
        BitmapDrawable d = new BitmapDrawable(getResources(), bmp);
        d.setFilterBitmap(false);
        ImageView img = new ImageView(this);
        img.setImageDrawable(d);

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(dp(48), 0, 0, 0);
        text.addView(label("Controle Retro 1.2", 34, 0xFFF0E9DA, true));
        text.addView(label("1. Aponta a câmara do iPhone ao código e abre no Safari.\n"
                + "2. No Safari: Partilhar, Adicionar ao ecrã principal."
                , 19, 0xFFC9C2B4, false));
        text.addView(address = label("", 16, 0xFF9A9488, false));
        text.addView(status = label("", 19, 0xFFFF4A32, true));

        text.addView(setup = new Button(this), new LinearLayout.LayoutParams(-2, -2));
        setup.setOnClickListener(v -> {
            boolean dev = Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
            for (String a : dev ? new String[]{Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_SETTINGS}
                    : new String[]{Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS})
                try { startActivity(new Intent(a)); return; } catch (ActivityNotFoundException e) { /* tenta o seguinte */ }
        });

        LinearLayout root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF171614);
        root.setPadding(dp(48), dp(27), dp(48), dp(27));
        root.addView(img, new LinearLayout.LayoutParams(dp(300), dp(300)));
        root.addView(text, new LinearLayout.LayoutParams(dp(470), -2));
        setContentView(root);
        this.path = path;
    }
    private String path;
    private final Runnable tick = new Runnable() {
        public void run() {
            InetAddress ip = Mdns.lan();
            address.setText(ip == null ? "" : "Se não abrir, escreve no Safari:\nhttp://" + ip.getHostAddress() + path);
            RemoteService s = RemoteService.current;
            String stage = s == null ? "" : s.link.stage;
            boolean dev = Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
            setup.setVisibility(stage.equals("off") ? View.VISIBLE : View.GONE);
            setup.setText(dev ? "Abrir Opções de programador" : "Abrir Acerca de");
            status.setText(ip == null ? "A TV está sem rede" : RemoteService.problem != null ? "Erro: " + RemoteService.problem
                    : stage.equals("ok") ? "Pronto a usar"
                    : stage.equals("off") ? (dev ? "Falta ligar a Depuração USB nas Opções de programador."
                            : "Em Acerca de, carrega 7 vezes em Compilação. Depois volta aqui.")
                    : stage.equals("auth") ? "Na janela que apareceu, marca Permitir sempre e aceita."
                    : "A ligar… " + (s == null ? "" : s.link.error));
            h.postDelayed(this, 1000);
        }
    };
    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, 0, 0, dp(16));
        t.setLineSpacing(dp(4), 1);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
}
