package com.omar.spesa;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
import android.view.Gravity;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class MainActivity extends Activity {
    private static final int PHOTO_CAMERA = 101;
    private static final int PHOTO_GALLERY = 102;
    private static final int CARD_GALLERY = 103;
    private static final int VOICE_INPUT = 104;
    private WebView webView;
    private Uri cameraPhotoUri;
    private File cameraPhotoFile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(Color.rgb(11, 13, 16));
            getWindow().setNavigationBarColor(Color.rgb(11, 13, 16));

            webView = new WebView(this);
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(true);
            settings.setAllowContentAccess(true);
            settings.setBuiltInZoomControls(false);
            settings.setDisplayZoomControls(false);

            webView.setWebViewClient(new WebViewClient());
            webView.setWebChromeClient(new WebChromeClient());
            webView.addJavascriptInterface(new SpesaBridge(), "SpesaNative");
            webView.setBackgroundColor(Color.rgb(11, 13, 16));
            setContentView(webView);
            webView.loadUrl("file:///android_asset/index.html");
        } catch (Throwable error) {
            TextView fallback = new TextView(this);
            fallback.setText("Spesa non riesce ad avviarsi.\n\n"
                    + error.getClass().getSimpleName() + ": " + error.getMessage());
            fallback.setTextColor(Color.WHITE);
            fallback.setBackgroundColor(Color.rgb(11, 13, 16));
            fallback.setTextSize(16);
            fallback.setGravity(Gravity.CENTER);
            fallback.setPadding(40, 40, 40, 40);
            setContentView(fallback);
        }
    }

    private class SpesaBridge {
        @JavascriptInterface
        public void takePhoto() {
            runOnUiThread(() -> openCamera());
        }

        @JavascriptInterface
        public void pickImage() {
            runOnUiThread(() -> openGallery());
        }

        @JavascriptInterface
        public void pickCard() {
            runOnUiThread(() -> openCardGallery());
        }

        @JavascriptInterface
        public void dictateProducts() {
            runOnUiThread(() -> openVoiceInput());
        }
    }

    private void openVoiceInput() {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT");
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Detta tutta la lista della spesa, senza fermarti");
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            startActivityForResult(intent, VOICE_INPUT);
        } catch (Exception error) {
            reportVoiceResult("", "Dettatura non disponibile. Verifica che il servizio di riconoscimento vocale Android sia attivo.");
        }
    }

    private void reportVoiceResult(String text, String error) {
        callJavaScript("if(window.spesaVoiceResult) window.spesaVoiceResult("
                + JSONObject.quote(text) + "," + JSONObject.quote(error) + ");");
    }

    private void openCamera() {
        try {
            File photos = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (photos == null) throw new IOException("Archivio foto non disponibile");
            cameraPhotoFile = File.createTempFile("spesa_", ".jpg", photos);
            cameraPhotoUri = FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", cameraPhotoFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, cameraPhotoUri);
            intent.setClipData(ClipData.newUri(getContentResolver(), "Foto lista spesa", cameraPhotoUri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(intent, PHOTO_CAMERA);
        } catch (Exception error) {
            reportPhotoResult("", "Impossibile aprire la fotocamera: " + error.getMessage());
        }
    }

    private void openGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, PHOTO_GALLERY);
        } catch (Exception error) {
            reportPhotoResult("", "Impossibile aprire la galleria: " + error.getMessage());
        }
    }

    private void openCardGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, CARD_GALLERY);
        } catch (Exception error) {
            reportCardResult("", "Impossibile aprire la galleria.");
        }
    }

    private void reportCardResult(String image, String error) {
        callJavaScript("window.spesaCardResult(" + JSONObject.quote(image) + ","
                + JSONObject.quote(error) + ");");
    }

    private void importCardImage(Uri uri) {
        new Thread(() -> {
            Bitmap bitmap = null;
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(input, null, opts);
                }
                if (opts.outWidth <= 0 || opts.outHeight <= 0) throw new IOException("Immagine non valida");
                opts.inSampleSize = 1;
                while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 3500) {
                    opts.inSampleSize *= 2;
                }
                opts.inJustDecodeBounds = false;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    bitmap = BitmapFactory.decodeStream(input, null, opts);
                }
                if (bitmap == null) throw new IOException("Immagine non leggibile");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
                String mime = "image/png";
                if (output.size() > 900000) {
                    output.reset();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 96, output);
                    mime = "image/jpeg";
                }
                reportCardResult("data:" + mime + ";base64,"
                        + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP), "");
            } catch (Exception error) {
                reportCardResult("", "Impossibile importare la tessera: " + error.getMessage());
            } finally {
                if (bitmap != null) bitmap.recycle();
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VOICE_INPUT) {
            if (resultCode != RESULT_OK || data == null) {
                reportVoiceResult("", "Dettatura annullata.");
            } else {
                ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (results == null || results.isEmpty() || results.get(0) == null) {
                    reportVoiceResult("", "Nessun prodotto riconosciuto.");
                } else {
                    reportVoiceResult(results.get(0), "");
                }
            }
            return;
        }
        if (requestCode == CARD_GALLERY) {
            Uri selected = data != null ? data.getData() : null;
            if (resultCode != RESULT_OK || selected == null) {
                reportCardResult("", "Operazione annullata.");
            } else {
                importCardImage(selected);
            }
            return;
        }
        if (requestCode != PHOTO_CAMERA && requestCode != PHOTO_GALLERY) return;
        if (resultCode != RESULT_OK) {
            reportPhotoResult("", "Operazione annullata.");
            return;
        }
        Uri selected = requestCode == PHOTO_CAMERA
                ? cameraPhotoUri
                : data != null ? data.getData() : null;
        if (selected == null) {
            reportPhotoResult("", "Nessuna immagine ricevuta.");
            return;
        }
        if (requestCode == PHOTO_CAMERA && (cameraPhotoFile == null
                || !cameraPhotoFile.isFile() || cameraPhotoFile.length() == 0)) {
            reportPhotoResult("", "La fotocamera non ha salvato la foto.");
            return;
        }
        readTextFromPhoto(selected);
    }

    private void readTextFromPhoto(Uri photo) {
        reportPhotoStatus("Lettura delle scritte in corso…");
        try {
            InputImage image = InputImage.fromFilePath(this, photo);
            TextRecognizer recognizer =
                    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            recognizer.process(image)
                    .addOnSuccessListener(result -> reportPhotoResult(result.getText(), ""))
                    .addOnFailureListener(error -> reportPhotoResult("",
                            "Non riesco a leggere la foto: " + error.getMessage()))
                    .addOnCompleteListener(task -> recognizer.close());
        } catch (Exception error) {
            reportPhotoResult("", "Impossibile leggere l'immagine: " + error.getMessage());
        }
    }

    private void callJavaScript(String expression) {
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(expression, null);
        });
    }

    private void reportPhotoStatus(String status) {
        callJavaScript("window.spesaOCRStatus(" + JSONObject.quote(status) + ");");
    }

    private void reportPhotoResult(String text, String error) {
        callJavaScript("window.spesaOCRResult(" + JSONObject.quote(text) + ","
                + JSONObject.quote(error) + ");");
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            finish();
        }
    }
}
