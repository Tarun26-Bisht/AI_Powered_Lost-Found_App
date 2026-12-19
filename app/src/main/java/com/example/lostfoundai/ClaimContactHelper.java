package com.example.lostfoundai;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

final class ClaimContactHelper {

    private ClaimContactHelper() {
    }

    static void show(Activity activity, DocumentReference claimReference) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(activity, "Sign in to exchange contact details.", Toast.LENGTH_LONG)
                    .show();
            return;
        }

        claimReference.get()
                .addOnSuccessListener(claim -> loadApprovedClaim(
                        activity,
                        claimReference,
                        claim,
                        currentUser.getUid()
                ))
                .addOnFailureListener(error -> showError(
                        activity,
                        "Could not load this claim's contact details."
                ));
    }

    private static void loadApprovedClaim(
            Activity activity,
            DocumentReference claimReference,
            DocumentSnapshot claim,
            String uid
    ) {
        if (!claim.exists()) {
            showError(activity, "This claim is no longer available.");
            return;
        }
        String status = claim.getString("status");
        if (!"Approved".equals(status) && !"Returned".equals(status)) {
            showError(activity, "Contact sharing is available after a claim is approved.");
            return;
        }

        String claimantId = claim.getString("claimantId");
        String reportId = claim.getString("reportId");
        if (claimantId == null || reportId == null) {
            showError(activity, "This claim is missing required information.");
            return;
        }

        boolean isClaimant = uid.equals(claimantId);
        String ownerId = claim.getString("reportOwnerId");
        if (ownerId != null) {
            loadContactDocuments(
                    activity,
                    claimReference,
                    uid,
                    claimantId,
                    ownerId,
                    isClaimant
            );
            return;
        }

        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(reportId)
                .get()
                .addOnSuccessListener(report -> {
                    if (!report.exists()) {
                        showError(activity, "The item report is no longer available.");
                        return;
                    }
                    loadContactDocuments(
                            activity,
                            claimReference,
                            uid,
                            claimantId,
                            report.getString("userId"),
                            isClaimant
                    );
                })
                .addOnFailureListener(error -> showError(
                        activity,
                        "Could not load the item report."
                ));
    }

    private static void loadContactDocuments(
            Activity activity,
            DocumentReference claimReference,
            String uid,
            String claimantId,
            String ownerId,
            boolean isClaimant
    ) {
        if (ownerId == null || (!isClaimant && !uid.equals(ownerId))) {
            showError(activity, "Only the claimant and report owner can share contacts.");
            return;
        }

        String otherUserId = isClaimant ? ownerId : claimantId;
        DocumentReference contacts = claimReference.collection("contacts")
                .document(uid);
        DocumentReference otherContact = claimReference.collection("contacts")
                .document(otherUserId);
        FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .get()
                .addOnSuccessListener(profile -> contacts.get()
                        .addOnSuccessListener(own -> otherContact.get()
                                .addOnSuccessListener(other ->
                                        showContactDialog(
                                                activity,
                                                contacts,
                                                own,
                                                other,
                                                profile.getString("phone"),
                                                isClaimant
                                        ))
                                .addOnFailureListener(error -> showError(
                                        activity,
                                        "Could not load the other participant's shared contact."
                                )))
                        .addOnFailureListener(error -> showError(
                                activity,
                                "Could not load your shared contact."
                        )))
                .addOnFailureListener(error -> showError(
                        activity,
                        "Could not load your profile phone number."
                ));
    }

    private static void showContactDialog(
            Activity activity,
            DocumentReference ownContact,
            DocumentSnapshot own,
            DocumentSnapshot other,
            String profilePhone,
            boolean isClaimant
    ) {
        if (activity.isFinishing()) {
            return;
        }

        String otherPhone = other.exists() ? other.getString("phone") : null;
        String otherLabel = isClaimant ? "Finder" : "Claimant";
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int sidePadding = dp(activity, 24);
        form.setPadding(sidePadding, dp(activity, 8), sidePadding, 0);

        TextView otherContactText = new TextView(activity);
        otherContactText.setText(otherPhone == null || otherPhone.trim().isEmpty()
                ? otherLabel + " has not shared a phone number yet."
                : otherLabel + " shared: " + otherPhone);
        form.addView(otherContactText);

        EditText phoneInput = new EditText(activity);
        phoneInput.setHint("Local number or +country code");
        phoneInput.setInputType(InputType.TYPE_CLASS_PHONE);
        String savedPhone = own.exists() ? own.getString("phone") : null;
        phoneInput.setText(savedPhone == null ? profilePhone : savedPhone);
        LinearLayout.LayoutParams phoneParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        phoneParams.topMargin = dp(activity, 12);
        form.addView(phoneInput, phoneParams);

        CheckBox sharePhone = new CheckBox(activity);
        sharePhone.setText("Share my phone with the other participant");
        sharePhone.setChecked(own.exists());
        form.addView(sharePhone);

        TextView privacyNote = new TextView(activity);
        privacyNote.setText(
                "Your number is shared only with the other person on this approved claim. "
                        + "Uncheck this and save to stop sharing. Local numbers can be "
                        + "called; WhatsApp requires a number with its country code."
        );
        form.addView(privacyNote);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle("Arrange a safe return")
                .setView(form)
                .setPositiveButton("Save sharing", null);
        boolean hasOtherPhone = otherPhone != null && !otherPhone.trim().isEmpty();
        boolean otherPhoneHasCountryCode =
                hasOtherPhone && PhoneNumberHelper.isInternational(otherPhone);
        if (!hasOtherPhone) {
            builder.setNegativeButton("Close", null);
        } else if (otherPhoneHasCountryCode) {
            builder.setNeutralButton("WhatsApp", null)
                    .setNegativeButton("Call", null);
        } else {
            builder.setNegativeButton("Call", null);
        }

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                    saveContact(
                            activity,
                            ownContact,
                            phoneInput,
                            sharePhone.isChecked(),
                            dialog
                    ));
            if (otherPhoneHasCountryCode) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
                        openWhatsApp(activity, otherPhone));
            }
            if (hasOtherPhone) {
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view ->
                        openDialer(activity, otherPhone));
            }
        });
        dialog.show();
    }

    private static void saveContact(
            Activity activity,
            DocumentReference ownContact,
            EditText phoneInput,
            boolean share,
            AlertDialog dialog
    ) {
        if (!share) {
            ownContact.delete()
                    .addOnSuccessListener(unused -> {
                        Toast.makeText(
                                activity,
                                "Your contact is no longer shared.",
                                Toast.LENGTH_SHORT
                        ).show();
                        dialog.dismiss();
                    })
                    .addOnFailureListener(error -> showError(
                            activity,
                            "Could not stop sharing your contact."
                    ));
            return;
        }

        String phone = PhoneNumberHelper.normalize(
                phoneInput.getText().toString()
        );
        if (phone == null) {
            phoneInput.setError(
                    "Enter a local 7-15 digit number, or an international number with + and country code."
            );
            phoneInput.requestFocus();
            return;
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            showError(activity, "Sign in again before sharing your contact.");
            return;
        }
        Map<String, Object> contact = new HashMap<>();
        contact.put("userId", user.getUid());
        contact.put("phone", phone);
        contact.put("updatedAt", FieldValue.serverTimestamp());
        ownContact.set(contact)
                .addOnSuccessListener(unused -> {
                    Toast.makeText(
                            activity,
                            "Your phone is shared with the other claim participant.",
                            Toast.LENGTH_SHORT
                    ).show();
                    dialog.dismiss();
                })
                .addOnFailureListener(error -> showError(
                        activity,
                        "Could not save your contact. Make sure the claim is approved."
                ));
    }

    private static void openWhatsApp(Activity activity, String phone) {
        if (!PhoneNumberHelper.isInternational(phone)) {
            showError(
                    activity,
                    "WhatsApp needs a country code. Ask the other person to add + and their country code."
            );
            return;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        openExternal(activity, new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/" + digits)
        ));
    }

    private static void openDialer(Activity activity, String phone) {
        openExternal(activity, new Intent(
                Intent.ACTION_DIAL,
                Uri.parse("tel:" + Uri.encode(phone))
        ));
    }

    private static void openExternal(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException error) {
            showError(activity, "No app is available to open this contact action.");
        }
    }

    private static void showError(Activity activity, String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    private static int dp(Activity activity, int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density);
    }
}
