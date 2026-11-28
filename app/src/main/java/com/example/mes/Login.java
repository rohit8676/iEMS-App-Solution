package com.example.mes;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.widget.NestedScrollView;

import com.example.mes.api.login.LoginApi;
import com.example.mes.api.login.UserSession;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class Login extends BaseActivity {

    private NestedScrollView mainScrollView;
    private TextInputLayout tilUsernameOrEmail;
    private TextInputLayout tilPassword;
    private TextInputEditText etUsernameOrEmail;
    private TextInputEditText etPassword;
    private MaterialButton btnLogin;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Check if user session is active
        if (UserSession.isLoggedIn(this)) {
            Intent intent = new Intent(Login.this, MainActivity.class);
            startActivity(intent);
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        initViews();
        setupListeners();
    }

    private void initViews() {
        mainScrollView = findViewById(R.id.main);
        tilUsernameOrEmail = findViewById(R.id.tilUsernameOrEmail);
        tilPassword = findViewById(R.id.tilPassword);
        etUsernameOrEmail = findViewById(R.id.etUsernameOrEmail);
        etPassword = findViewById(R.id.etPassword);
        btnLogin = findViewById(R.id.btnLogin);
        progressBar = findViewById(R.id.progressBar);
    }

    private void setupListeners() {
        // Clear errors as user types
        TextWatcher clearErrorTextWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilUsernameOrEmail.setError(null);
                tilPassword.setError(null);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        };

        if (etUsernameOrEmail != null) {
            etUsernameOrEmail.addTextChangedListener(clearErrorTextWatcher);
            etUsernameOrEmail.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && mainScrollView != null) {
                    mainScrollView.postDelayed(() -> mainScrollView.smoothScrollTo(0, tilUsernameOrEmail.getTop()), 100);
                }
            });
        }

        if (etPassword != null) {
            etPassword.addTextChangedListener(clearErrorTextWatcher);
            etPassword.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && mainScrollView != null) {
                    mainScrollView.postDelayed(() -> mainScrollView.smoothScrollTo(0, tilPassword.getTop()), 100);
                }
            });

            etPassword.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    performLogin();
                    return true;
                }
                return false;
            });
        }

        if (btnLogin != null) {
            btnLogin.setOnClickListener(v -> performLogin());
        }
    }

    private void performLogin() {
        hideKeyboard();

        String usernameOrEmail = etUsernameOrEmail != null && etUsernameOrEmail.getText() != null ? etUsernameOrEmail.getText().toString().trim() : "";
        String password = etPassword != null && etPassword.getText() != null ? etPassword.getText().toString().trim() : "";

        boolean isValid = true;

        if (TextUtils.isEmpty(usernameOrEmail)) {
            tilUsernameOrEmail.setError(getString(R.string.error_empty_username_or_email));
            isValid = false;
        } else if (!isValidUsernameOrEmail(usernameOrEmail)) {
            tilUsernameOrEmail.setError(getString(R.string.error_invalid_username_or_email));
            isValid = false;
        } else {
            tilUsernameOrEmail.setError(null);
        }

        if (TextUtils.isEmpty(password)) {
            tilPassword.setError(getString(R.string.error_empty_password));
            isValid = false;
        } else if (password.length() < 6) {
            tilPassword.setError(getString(R.string.error_short_password));
            isValid = false;
        } else {
            tilPassword.setError(null);
        }

        if (!isValid) return;

        // Show loading state
        setLoading(true);

        // Validate user login via LoginApi in com.example.mes.api.login subfolder
        LoginApi.validateLogin(usernameOrEmail, password, new LoginApi.AuthCallback() {
            @Override
            public void onSuccess(String username, String role, String name) {
                setLoading(false);

                // Save session
                UserSession.saveUserSession(Login.this, username, name, role);

                Toast.makeText(Login.this, "Welcome " + name + " (" + role + ")", Toast.LENGTH_SHORT).show();

                Intent intent = new Intent(Login.this, MainActivity.class);
                intent.putExtra("EXTRA_USERNAME", username);
                intent.putExtra("EXTRA_ROLE", role);
                intent.putExtra("EXTRA_NAME", name);
                startActivity(intent);
                finish();
            }

            @Override
            public void onFailure(String errorMessage) {
                setLoading(false);
                Toast.makeText(Login.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private boolean isValidUsernameOrEmail(String input) {
        if (input.contains("@")) {
            return Patterns.EMAIL_ADDRESS.matcher(input).matches();
        } else {
            // Valid username: at least 3 characters
            return input.length() >= 3;
        }
    }

    private void setLoading(boolean isLoading) {
        if (progressBar != null) {
            progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        }
        if (btnLogin != null) {
            btnLogin.setEnabled(!isLoading);
            btnLogin.setText(isLoading ? "" : getString(R.string.login_button));
        }
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }
}