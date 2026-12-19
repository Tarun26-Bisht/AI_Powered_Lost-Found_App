
package com.example.lostfoundai;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;

public class LoginActivity extends AppCompatActivity {

    private EditText emailInput;
    private EditText passwordInput;

    private Button loginButton;
    private Button googleSignInButton;
    private TextView signupText;
    private TextView forgotPassword;

    private FirebaseAuth mAuth;
    private GoogleAuthHelper googleAuthHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        // Initialize Firebase Authentication
        mAuth = FirebaseAuth.getInstance();
        googleAuthHelper = new GoogleAuthHelper(this);

        // Connect Java with XML
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);

        loginButton = findViewById(R.id.loginButton);
        googleSignInButton = findViewById(R.id.googleSignInButton);
        signupText = findViewById(R.id.signupText);
        forgotPassword = findViewById(R.id.forgotPassword);

        // Login button
        loginButton.setOnClickListener(v -> validateLogin());
        googleSignInButton.setOnClickListener(v -> signInWithGoogle());

        // Open Sign Up
        signupText.setOnClickListener(v -> {
            Intent intent = new Intent(
                    LoginActivity.this,
                    SignupActivity.class
            );
            startActivity(intent);
        });

        // Forgot Password
        forgotPassword.setOnClickListener(v -> resetPassword());
    }

    private void signInWithGoogle() {
        googleSignInButton.setEnabled(false);
        loginButton.setEnabled(false);
        googleAuthHelper.signIn(new GoogleAuthHelper.Callback() {
            @Override
            public void onSuccess() {
                Intent intent = new Intent(LoginActivity.this, HomeActivity.class);
                intent.setFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                );
                startActivity(intent);
                finish();
            }

            @Override
            public void onFailure(String message) {
                googleSignInButton.setEnabled(true);
                loginButton.setEnabled(true);
                new AlertDialog.Builder(LoginActivity.this)
                        .setTitle("Google sign-in unavailable")
                        .setMessage(message)
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    private void validateLogin() {

        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();

        // Check email
        if (email.isEmpty()) {
            emailInput.setError("Please enter your email");
            emailInput.requestFocus();
            return;
        }

        // Check email format
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.setError("Please enter a valid email");
            emailInput.requestFocus();
            return;
        }

        // Check password
        if (password.isEmpty()) {
            passwordInput.setError("Please enter your password");
            passwordInput.requestFocus();
            return;
        }

        if (password.length() < 6) {
            passwordInput.setError(
                    "Password must be at least 6 characters"
            );
            passwordInput.requestFocus();
            return;
        }

        // Sign in using Firebase Authentication
        loginButton.setEnabled(false);

        mAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {

                    loginButton.setEnabled(true);

                    if (task.isSuccessful()) {

                        Toast.makeText(
                                LoginActivity.this,
                                "Login successful!",
                                Toast.LENGTH_SHORT
                        ).show();

                        Intent intent = new Intent(
                                LoginActivity.this,
                                HomeActivity.class
                        );

                        // Prevent returning to login using Back
                        intent.setFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        );

                        startActivity(intent);
                        finish();

                    } else {

                        String error = task.getException() != null
                                ? task.getException().getLocalizedMessage()
                                : "Please check your credentials.";

                        Toast.makeText(
                                LoginActivity.this,
                                "Login failed: " + error,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }

    private void resetPassword() {

        String email = emailInput.getText().toString().trim();

        if (email.isEmpty()) {
            emailInput.setError(
                    "Enter your email to reset your password"
            );
            emailInput.requestFocus();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.setError("Please enter a valid email");
            emailInput.requestFocus();
            return;
        }

        forgotPassword.setEnabled(false);

        mAuth.sendPasswordResetEmail(email)
                .addOnCompleteListener(this, task -> {

                    forgotPassword.setEnabled(true);

                    if (task.isSuccessful()) {
                        Toast.makeText(
                                LoginActivity.this,
                                "If the account exists, a password reset email will be sent.",
                                Toast.LENGTH_LONG
                        ).show();
                    } else {
                        Toast.makeText(
                                LoginActivity.this,
                                "Could not send reset email. Please try again.",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }
}
