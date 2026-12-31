package pt.verissimo.controle;

import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.lang.reflect.Method;
import java.text.Normalizer;

/**
 * Corre à parte, com as permissões da depuração ADB, e injeta teclas no sistema.
 * Recebe uma linha por comando: "K codigo press|down|up", "T texto", "A pacote/atividade".
 */
public final class Injector {
    private static Object manager;
    private static Method inject;

    public static void main(String[] args) throws Exception {
        try {
            Class<?> c = Class.forName("android.hardware.input.InputManager");
            manager = c.getMethod("getInstance").invoke(null);
            inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Exception e) { System.out.println("injetor: " + e); System.exit(1); }
        System.out.println("READY");
        System.out.flush();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        for (String l; (l = in.readLine()) != null; ) {
            try {
                if (l.startsWith("K ")) {
                    String[] p = l.split(" ");
                    int code = Integer.parseInt(p[1]);
                    if (!p[2].equals("up")) key(KeyEvent.ACTION_DOWN, code, 0);
                    if (p[2].equals("down")) key(KeyEvent.ACTION_DOWN, code, 1);
                    if (!p[2].equals("down")) key(KeyEvent.ACTION_UP, code, 0);
                } else if (l.startsWith("T ")) text(l.substring(2));
                else if (l.startsWith("A ")) new ProcessBuilder("am", "start", "-a", "android.intent.action.MAIN",
                        "-c", "android.intent.category.LEANBACK_LAUNCHER", "-f", "0x10200000", "-n", l.substring(2))
                        .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            } catch (Exception e) {
                Throwable t = e.getCause() != null ? e.getCause() : e;
                System.out.println("comando: " + t);
                System.out.flush();
            }
        }
        System.exit(0);
    }

    private static long down;
    private static void key(int action, int code, int repeat) throws Exception {
        long now = SystemClock.uptimeMillis();
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) down = now;
        send(new KeyEvent(down, now, action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                repeat > 0 ? KeyEvent.FLAG_LONG_PRESS : 0, InputDevice.SOURCE_KEYBOARD));
    }
    private static void send(InputEvent e) throws Exception { inject.invoke(manager, e, 0); }

    private static void text(String t) throws Exception {
        KeyCharacterMap map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        for (char c : Normalizer.normalize(t, Normalizer.Form.NFC).toCharArray()) {
            KeyEvent[] ev = map.getEvents(new char[]{c});
            if (ev == null) {
                // Acentos: primeiro a tecla morta, depois a letra. Sem tecla morta, vai só a letra.
                String d = Normalizer.normalize("" + c, Normalizer.Form.NFD);
                if (d.length() == 2) ev = map.getEvents(new char[]{d.charAt(1), d.charAt(0)});
                if (ev == null) ev = map.getEvents(new char[]{d.charAt(0)});
            }
            if (ev != null) for (KeyEvent e : ev) send(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0));
        }
    }
}
