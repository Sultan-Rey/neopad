package com.majorware.neopad;

import android.os.Bundle;
import android.view.KeyEvent;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class MainActivity extends AppCompatActivity {

    public interface HardwareKeyHandler {
        boolean onHardwareKeyEvent(KeyEvent event);
    }

    private HardwareKeyHandler hardwareKeyHandler;

    public void setHardwareKeyHandler(HardwareKeyHandler handler) {
        this.hardwareKeyHandler = handler;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // Initialisation Google AdMob (SDK publicitaire)
        AdManager.getInstance().initialize(this);

        // Initialisation Google Play Billing (Achats in-app)
        BillingManager.getInstance(this);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Interception des touches physiques (Volume + / -) si un gestionnaire est actif
        if (hardwareKeyHandler != null && hardwareKeyHandler.onHardwareKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
