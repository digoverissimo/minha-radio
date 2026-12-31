package pt.verissimo.controle;

import android.content.*;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { RemoteService.launch(c); }
}
