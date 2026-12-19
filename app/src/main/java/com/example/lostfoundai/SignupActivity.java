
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
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class SignupActivity extends AppCompatActivity {

    private EditText nameInput;
    private EditText emailInput;
    private EditText phoneInput;
    private EditText passwordInput;
    private EditText confirmPasswordInput;

    private Button signupButton;
    private Button googleSignInButton;
    private TextView loginText;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private GoogleAuthHelper googleAuthHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_signup);

        // Initialize Firebase
        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        googleAuthHelper = new GoogleAuthHelper(this);

        // Connect Java with XML components
        nameInput = findViewById(R.id.nameInput);
        emailInput = findViewById(R.id.signupEmailInput);
        phoneInput = findViewById(R.id.phoneInput);
        passwordInput = findViewById(R.id.signupPasswordInput);
        confirmPasswordInput = findViewById(R.id.confirmPasswordInput);

        signupButton = findViewById(R.id.signupButton);
        googleSignInButton = findViewById(R.id.googleSignInButton);
        loginText = findViewById(R.id.loginText);

        // Create account
        signupButton.setOnClickListener(v -> validateForm());
        googleSignInButton.setOnClickListener(v -> signInWithGoogle());

        // Back to Login
        loginText.setOnClickListener(v -> {
            Intent intent = new Intent(
                    SignupActivity.this,
                    LoginActivity.class
            );
            startActivity(intent);
            finish();
        });
    }

    private void signInWithGoogle() {
        googleSignInButton.setEnabled(false);
        signupButton.setEnabled(false);
        googleAuthHelper.signIn(new GoogleAuthHelper.Callback() {
            @Override
            public void onSuccess() {
                Intent intent = new Intent(SignupActivity.this, HomeActivity.class);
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
                signupButton.setEnabled(true);
                new AlertDialog.Builder(SignupActivity.this)
                        .setTitle("Google sign-in unavailable")
                        .setMessage(message)
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    private void validateForm() {

        String name = nameInput.getText().toString().trim();
        String email = emailInput.getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);
        String phone = phoneInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        String confirmPassword = confirmPasswordInput.getText().toString();

        if (name.isEmpty()) {
            nameInput.setError("Please enter your name");
            nameInput.requestFocus();
            return;
        }

        if (email.isEmpty()) {
            emailInput.setError("Please enter your email");
            emailInput.requestFocus();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInput.setError("Please enter a valid email");
            emailInput.requestFocus();
            return;
        }

        if (phone.isEmpty()) {
            phoneInput.setError("Please enter your phone number");
            phoneInput.requestFocus();
            return;
        }

        if (password.isEmpty()) {
            passwordInput.setError("Please enter a password");
            passwordInput.requestFocus();
            return;
        }

        if (password.length() < 6) {
            passwordInput.setError("Password must be at least 6 characters");
            passwordInput.requestFocus();
            return;
        }

        if (confirmPassword.isEmpty()) {
            confirmPasswordInput.setError("Please confirm your password");
            confirmPasswordInput.requestFocus();
            return;
        }

        if (!password.equals(confirmPassword)) {
            confirmPasswordInput.setError("Passwords do not match");
            confirmPasswordInput.requestFocus();
            return;
        }

        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null) {
            if (email.equalsIgnoreCase(currentUser.getEmail())) {
                signupButton.setEnabled(false);
                saveUserProfile(currentUser, name, email, phone);
            } else {
                Toast.makeText(
                        this,
                        "Sign out of the current account before creating another one.",
                        Toast.LENGTH_LONG
                ).show();
            }
            return;
        }

        createFirebaseAccount(name, email, phone, password);
    }

    private void createFirebaseAccount(
            String name,
            String email,
            String phone,
            String password
    ) {
        signupButton.setEnabled(false);

        mAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {

                    if (task.isSuccessful()) {

                        if (mAuth.getCurrentUser() == null) {
                            signupButton.setEnabled(true);
                            Toast.makeText(
                                    this,
                                    "Account created, but user details could not be loaded.",
                                    Toast.LENGTH_LONG
                            ).show();
                            return;
                        }

                        saveUserProfile(mAuth.getCurrentUser(), name, email, phone);

                    } else {
                        signupButton.setEnabled(true);

                        String error = task.getException() != null
                                ? task.getException().getLocalizedMessage()
                                : "Please try again.";

                        Toast.makeText(
                                SignupActivity.this,
                                "Signup failed: " + error,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }

private void saveUserProfile(
        FirebaseUser user,
        String name,
        String email,
        String phone
) {
    if (user == null) {
        signupButton.setEnabled(true);
        Toast.makeText(
                this,
                "Account is signed in, but the profile cannot be saved yet.",
                Toast.LENGTH_LONG
        ).show();
        return;
    }

    com.google.firebase.firestore.DocumentReference profile =
            db.collection("users").document(user.getUid());
    profile.get()
            .addOnSuccessListener(existingProfile -> {
                Map<String, Object> userData = new HashMap<>();
                if (existingProfile.exists()) {
                    userData.put("name", name);
                    userData.put("phone", phone);
                    userData.put("updatedAt", FieldValue.serverTimestamp());
                    profile.update(userData)
                            .addOnSuccessListener(unused -> finishSignup())
                            .addOnFailureListener(this::showProfileSaveFailure);
                } else {
                    userData.put("name", name);
                    userData.put("email", email);
                    userData.put("phone", phone);
                    userData.put("createdAt", FieldValue.serverTimestamp());
                    profile.set(userData, SetOptions.merge())
                            .addOnSuccessListener(unused -> finishSignup())
                            .addOnFailureListener(this::showProfileSaveFailure);
                }
            })
            .addOnFailureListener(this::showProfileSaveFailure);
}

private void finishSignup() {
    Toast.makeText(
            this,
            "Account created successfully!",
            Toast.LENGTH_LONG
    ).show();
    Intent intent = new Intent(this, HomeActivity.class);
    intent.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
    );
    startActivity(intent);
    finish();
}

private void showProfileSaveFailure(Exception error) {
    signupButton.setEnabled(true);
    Toast.makeText(
            this,
            "Account exists, but profile saving failed. Check your connection and tap Create Account to retry: "
                    + error.getLocalizedMessage(),
            Toast.LENGTH_LONG
    ).show();
}
}
