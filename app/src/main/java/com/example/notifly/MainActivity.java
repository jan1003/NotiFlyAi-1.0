package com.example.notifly;

import android.content.Intent;
import android.os.Bundle;
import androidx.core.view.WindowCompat;
import com.google.firebase.auth.FirebaseAuth;

public class MainActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FirebaseAuth auth = FirebaseAuth.getInstance();
        Intent intent;
        if (auth.getCurrentUser() != null) {
            intent = new Intent(this, UsersActivity.class);
        } else {
            intent = new Intent(this, LoginActivity.class);
        }
        startActivity(intent);
        finish();
    }
}
