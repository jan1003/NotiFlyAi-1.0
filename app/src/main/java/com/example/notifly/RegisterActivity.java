package com.example.notifly;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.notifly.databinding.ActivityRegisterBinding;
import com.example.notifly.models.User;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

public class RegisterActivity extends AppCompatActivity {

    private static final String TAG = "RegisterActivity";

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private ActivityRegisterBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        binding.toolbarRegister.setNavigationOnClickListener(v -> finishWithTransition());

        UiHelper.animateFadeSlideIn(binding.ivLogo, 0);
        UiHelper.animateFadeSlideIn(binding.tvRegisterTitle, 40);
        UiHelper.animateFadeSlideIn(binding.tvRegisterSubtitle, 70);
        UiHelper.animateFadeSlideIn(binding.cardRegisterForm, 100);
        UiHelper.animateFadeSlideIn(binding.tvGoToLogin, 140);
        UiHelper.applyPressEffect(binding.btnRegister);

        clearErrorsOnInput();

        binding.etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                registerUser();
                return true;
            }
            return false;
        });

        binding.btnRegister.setOnClickListener(v -> registerUser());

        binding.tvGoToLogin.setOnClickListener(v -> finishWithTransition());
    }

    private void clearErrorsOnInput() {
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                binding.tilName.setError(null);
                binding.tilEmail.setError(null);
                binding.tilPassword.setError(null);
                binding.tvRegisterError.setVisibility(View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        };
        binding.etName.addTextChangedListener(watcher);
        binding.etEmail.addTextChangedListener(watcher);
        binding.etPassword.addTextChangedListener(watcher);
    }

    private void registerUser() {
        String name = getText(binding.etName);
        String email = getText(binding.etEmail);
        String pass = getText(binding.etPassword);

        if (name.isEmpty()) {
            binding.tilName.setError(getString(R.string.error_empty_name));
            binding.etName.requestFocus();
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.setError(getString(R.string.error_invalid_email));
            binding.etEmail.requestFocus();
            return;
        }
        if (pass.length() < 6) {
            binding.tilPassword.setError(getString(R.string.error_short_password));
            binding.etPassword.requestFocus();
            return;
        }

        setLoading(true);
        binding.tvRegisterError.setVisibility(View.GONE);

        mAuth.createUserWithEmailAndPassword(email, pass)
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!task.isSuccessful()) {
                        setLoading(false);
                        showError(getString(
                                R.string.register_error_prefix,
                                UiHelper.safeErrorMessage(this, task.getException())
                        ));
                        return;
                    }

                    FirebaseUser fUser = mAuth.getCurrentUser();
                    if (fUser == null) {
                        setLoading(false);
                        showError(getString(R.string.register_error_prefix, getString(R.string.error_unknown)));
                        return;
                    }

                    String uid = fUser.getUid();
                    User newUser = new User(uid, name, email);

                    // Всегда сохраняем профиль в Firestore, независимо от отправки письма подтверждения
                    db.collection("users")
                            .document(uid)
                            .set(newUser)
                            .addOnCompleteListener(this, profileTask -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (!profileTask.isSuccessful()) {
                                    Log.e(TAG, "Ошибка сохранения профиля", profileTask.getException());
                                    setLoading(false);
                                    showError(getString(
                                            R.string.register_profile_error,
                                            UiHelper.safeErrorMessage(this, profileTask.getException())
                                    ));
                                    return;
                                }

                                fUser.sendEmailVerification()
                                        .addOnCompleteListener(this, emailTask -> {
                                            if (isFinishing() || isDestroyed()) return;
                                            setLoading(false);
                                            if (emailTask.isSuccessful()) {
                                                toast(getString(R.string.register_success_verified, email));
                                            } else {
                                                Log.w(TAG, "Не удалось отправить письмо подтверждения", emailTask.getException());
                                                toast(getString(R.string.register_success_no_email));
                                            }
                                            openUsersScreen();
                                        });
                            });
                });
    }

    private void openUsersScreen() {
        Intent intent = new Intent(RegisterActivity.this, UsersActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        UiHelper.applyOpenTransition(this);
        finish();
    }

    private void setLoading(boolean loading) {
        binding.btnRegister.setEnabled(!loading);
        binding.btnRegister.setText(loading ? "" : getString(R.string.action_register));
        binding.progressRegister.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.etName.setEnabled(!loading);
        binding.etEmail.setEnabled(!loading);
        binding.etPassword.setEnabled(!loading);
        binding.tvGoToLogin.setEnabled(!loading);
    }

    private void showError(String message) {
        binding.tvRegisterError.setText(message);
        UiHelper.animateViewVisible(binding.tvRegisterError);
    }

    private String getText(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void finishWithTransition() {
        finish();
        UiHelper.applyCloseTransition(this);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
