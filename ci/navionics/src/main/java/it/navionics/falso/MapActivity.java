package it.navionics.falso;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.navionics.singleAppMarineLakesHD.R;

/**
 * El mapa de Navionics, con lo que la 24.5.1 muestra en cada caso. Se elige al abrirla:
 * {@code --es muestra nada|planificando|ruta|trazado}.
 */
public class MapActivity extends Activity {
    private Button route;
    private Button track;
    private LinearLayout console;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        route = button("Route", R.id.routeButton);
        track = button("Start", R.id.trackButton);
        // Como la de verdad: una caja que no dice nada por sí misma, con números adentro.
        console = new LinearLayout(this);
        console.setId(R.id.route_navigation_console);
        TextView distance = new TextView(this);
        distance.setText("3.2 nm");
        console.addView(distance);
        LinearLayout map = new LinearLayout(this);
        map.setOrientation(LinearLayout.VERTICAL);
        map.setFitsSystemWindows(true);
        map.addView(console);
        map.addView(route);
        map.addView(track);
        setContentView(map);
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        show(intent);
    }

    private Button button(String text, int id) {
        Button button = new Button(this);
        button.setText(text);
        button.setId(id);
        return button;
    }

    private void show(Intent intent) {
        String what = String.valueOf(intent.getStringExtra("muestra"));
        console.setVisibility(what.equals("ruta") ? View.VISIBLE : View.GONE);
        route.setSelected(what.equals("ruta") || what.equals("planificando"));
        track.setSelected(what.equals("trazado"));
        track.setText(what.equals("trazado") ? "Stop" : "Start");
    }
}
