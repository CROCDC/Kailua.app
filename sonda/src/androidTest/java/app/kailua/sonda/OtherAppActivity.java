package app.kailua.sonda;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;

/**
 * Hace de Navionics: otra app, en otro proceso, que cuenta los toques que le llegan.
 *
 * En Java porque corre fuera del proceso de la sonda, donde está la biblioteca de Kotlin.
 */
public class OtherAppActivity extends Activity {
    private int touches = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Button chart = new Button(this);
        chart.setAllCaps(false);
        chart.setText("Toques: 0");
        chart.setOnClickListener(view -> chart.setText("Toques: " + ++touches));
        setContentView(chart);
    }
}
