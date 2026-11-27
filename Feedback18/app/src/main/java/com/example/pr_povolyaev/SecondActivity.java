package com.example.pr_povolyaev;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.snackbar.Snackbar;

public class SecondActivity extends AppCompatActivity {
    public static final String EXTRA_NAME = "com.example.pr_povolyaev.NAME";
    public static final String EXTRA_LENGTH = "com.example.pr_povolyaev.LENGTH";
    private String summary;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_second);
        // Читаем те же типы и ключи, что и при отправке с первого экрана.
        String name = getIntent().getStringExtra(EXTRA_NAME);
        int length = getIntent().getIntExtra(EXTRA_LENGTH, 0);
        summary = getString(R.string.summary, name == null ? "" : name, length);
        TextView result = findViewById(R.id.tvResult);
        result.setText(summary);
    }

    public void onShare(View view) {
        // Система предложит приложения, способные принять обычный текст.
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType(getString(R.string.share_type));
        share.putExtra(Intent.EXTRA_TEXT, summary);
        try {
            startActivity(Intent.createChooser(share, getString(R.string.share)));
        } catch (ActivityNotFoundException e) {
            Snackbar.make(view, R.string.no_share, Snackbar.LENGTH_LONG).show();
        }
    }

    public void onBack(View view) {
        finish();
    }
}
