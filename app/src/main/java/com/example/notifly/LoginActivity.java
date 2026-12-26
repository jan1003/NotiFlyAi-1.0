package com.example.notifly;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.notifly.databinding.ActivityLoginBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding binding;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mAuth = FirebaseAuth.getInstance();

        if (mAuth.getCurrentUser() != null) {
            goToUsersActivity();
            finish();
            return;
        }

        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        UiHelper.animateFadeSlideIn(binding.ivLogo, 0);
        UiHelper.animateFadeSlideIn(binding.tvLoginTitle, 40);
        UiHelper.animateFadeSlideIn(binding.tvLoginSubtitle, 70);
        UiHelper.animateFadeSlideIn(binding.cardLoginForm, 100);
        UiHelper.animateFadeSlideIn(binding.tvGoToRegister, 140);
        UiHelper.applyPressEffect(binding.btnLogin);

        clearErrorsOnInput();

        binding.etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });

        binding.btnLogin.setOnClickListener(view -> attemptLogin());

        binding.tvForgotPassword.setOnClickListener(view -> showResetPasswordDialog());

        binding.tvGoToRegister.setOnClickListener(view -> {
            startActivity(new Intent(LoginActivity.this, RegisterActivity.class));
            UiHelper.applyOpenTransition(LoginActivity.this);
        });
    }

    private void clearErrorsOnInput() {
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                binding.tilEmail.setError(null);
                binding.tilPassword.setError(null);
                binding.tvLoginError.setVisibility(View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        };
        binding.etEmail.addTextChangedListener(watcher);
        binding.etPassword.addTextChangedListener(watcher);
    }

    private void attemptLogin() {
        String email = getText(binding.etEmail);
        String pass = getText(binding.etPassword);

        if (email.isEmpty()) {
            binding.tilEmail.setError(getString(R.string.error_invalid_email));
            binding.etEmail.requestFocus();
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.setError(getString(R.string.error_invalid_email));
            binding.etEmail.requestFocus();
            return;
        }
        if (pass.isEmpty()) {
            binding.tilPassword.setError(getString(R.string.error_fill_all_fields));
            binding.etPassword.requestFocus();
            return;
        }

        setLoading(true);
        binding.tvLoginError.setVisibility(View.GONE);

        mAuth.signInWithEmailAndPassword(email, pass)
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    if (task.isSuccessful()) {
                        toast(getString(R.string.login_success));
                        goToUsersActivity();
                        UiHelper.applyOpenTransition(LoginActivity.this);
                        finish();
                    } else {
                        String errorMsg = getString(
                                R.string.login_error_prefix,
                                UiHelper.safeErrorMessage(this, task.getException())
                        );
                        binding.tvLoginError.setText(errorMsg);
                        UiHelper.animateViewVisible(binding.tvLoginError);
                    }
                });
    }

    private void showResetPasswordDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_input, null);
        TextInputLayout til = dialogView.findViewById(R.id.tilDialogInput);
        TextInputEditText et = dialogView.findViewById(R.id.etDialogInput);
        til.setHint(getString(R.string.hint_email));
        et.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        String prefill = getText(binding.etEmail);
        if (!prefill.isEmpty()) {
            et.setText(prefill);
            et.setSelection(prefill.length());
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reset_password_title)
                .setMessage(R.string.reset_password_message)
                .setView(dialogView)
                .setPositiveButton(R.string.action_reset_send, (dialog, which) -> {
                    String email = et.getText() != null ? et.getText().toString().trim() : "";
                    if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                        toast(getString(R.string.error_invalid_email));
                        return;
                    }
                    mAuth.sendPasswordResetEmail(email)
                            .addOnCompleteListener(this, task -> {
                                if (task.isSuccessful()) {
                                    toast(getString(R.string.reset_password_sent));
                                } else {
                                    toast(getString(
                                            R.string.reset_password_error,
                                            UiHelper.safeErrorMessage(this, task.getException())
                                    ));
                                }
                            });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void setLoading(boolean loading) {
        binding.btnLogin.setEnabled(!loading);
        binding.btnLogin.setText(loading ? "" : getString(R.string.action_login));
        binding.progressLogin.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.etEmail.setEnabled(!loading);
        binding.etPassword.setEnabled(!loading);
        binding.tvGoToRegister.setEnabled(!loading);
        binding.tvForgotPassword.setEnabled(!loading);
    }

    private String getText(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void goToUsersActivity() {
        startActivity(new Intent(this, UsersActivity.class));
    }
}
