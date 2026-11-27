package com.example.pr_povolyaev;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.snackbar.Snackbar;

public class MainActivity extends AppCompatActivity {
    private EditText name, email, review;
    private TextView counter, result;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        name = findViewById(R.id.etName);
        email = findViewById(R.id.etEmail);
        review = findViewById(R.id.etReview);
        counter = findViewById(R.id.tvCount);
        result = findViewById(R.id.tvResult);

        // При редактировании сбрасываем старый результат и обновляем счётчик.
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateCounter();
                result.setText(null);
            }
            public void afterTextChanged(Editable s) {}
        };
        name.addTextChangedListener(watcher);
        email.addTextChangedListener(watcher);
        review.addTextChangedListener(watcher);
        updateCounter();

        findViewById(R.id.ivIllustration).setOnClickListener(v ->
                Snackbar.make(v, R.string.tip, Snackbar.LENGTH_LONG).show());
    }

    // Считаем кодовые точки Unicode, чтобы одиночный эмодзи считался один раз.
    private int reviewLength() {
        Editable text = review.getText();
        return Character.codePointCount(text, 0, text.length());
    }

    private void updateCounter() {
        counter.setText(getString(R.string.counter, reviewLength()));
    }

    private String author() {
        return name.getText().toString().trim();
    }

    private boolean invalid(EditText field, int message) {
        field.requestFocus();
        field.setError(getString(message));
        Snackbar.make(field, message, Snackbar.LENGTH_LONG).show();
        return false;
    }

    // Обе кнопки используют одну проверку текущих значений.
    private boolean validate() {
        if (author().isEmpty()) return invalid(name, R.string.name_error);
        if (!email.getText().toString().contains("@")) return invalid(email, R.string.email_error);
        if (reviewLength() < 10 || review.getText().toString().trim().isEmpty())
            return invalid(review, R.string.review_error);
        return true;
    }

    // Публичные обработчики вызываются через android:onClick в XML.
    public void onCalculate(View view) {
        if (validate()) result.setText(getString(R.string.summary, author(), reviewLength()));
    }

    public void onNext(View view) {
        if (!validate()) return;
        Intent intent = new Intent(this, SecondActivity.class);
        intent.putExtra(SecondActivity.EXTRA_NAME, author());
        intent.putExtra(SecondActivity.EXTRA_LENGTH, reviewLength());
        startActivity(intent);
    }
}
