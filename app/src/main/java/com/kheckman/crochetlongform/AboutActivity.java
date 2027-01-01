package com.kheckman.crochetlongform;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The version, what happens to the user's data, and the licences of the software inside the app. */
public final class AboutActivity extends Activity {
    private static final String PRIVACY = "https://crochet.heckman.party/privacy.html";

    private Updates updates;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_about);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        updates = new Updates(this, findViewById(R.id.version));
        findViewById(R.id.privacy).setOnClickListener(view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, PRIVACY, Toast.LENGTH_LONG).show();
            }
        });
        TextView text = findViewById(R.id.licence_text);
        findViewById(R.id.licences).setOnClickListener(view -> {
            text.setText(licences());
            text.setVisibility(View.VISIBLE);
            view.setVisibility(View.GONE);
        });
        findViewById(R.id.back).setOnClickListener(view -> finish());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        updates.onResult(requestCode);
    }

    private String licences() {
        try {
            return asset("photo/licences.txt") + "\n\n" + asset("photo/reader/LICENSE.txt");
        } catch (IOException e) {
            Log.w("Crochet", "Could not read the licences", e);
            return getString(R.string.about_licences_problem);
        }
    }

    private String asset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
