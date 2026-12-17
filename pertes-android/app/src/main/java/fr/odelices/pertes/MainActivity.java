package fr.odelices.pertes;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final int FILE_CHOOSER_REQUEST = 42;

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Choisir la sauvegarde"), FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl("file:///android_asset/index.html");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER_REQUEST && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        webView.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) MainActivity.super.onBackPressed();
        });
    }

    /** Pont JavaScript -> Android pour l'export des fichiers. */
    private class Bridge {

        /** Enregistre le fichier dans Téléchargements puis ouvre le menu de partage. */
        @JavascriptInterface
        public String exportFile(String fileName, String mimeType, String content) {
            return exportBytes(fileName, mimeType, content.getBytes(StandardCharsets.UTF_8));
        }

        /** Même chose pour un fichier binaire (PDF, Excel) transmis en base64. */
        @JavascriptInterface
        public String exportBase64(String fileName, String mimeType, String base64) {
            return exportBytes(fileName, mimeType, Base64.decode(base64, Base64.DEFAULT));
        }

        /** Ouvre la fenêtre d'impression Android (imprimante thermique, Wi-Fi, Bluetooth…). */
        @JavascriptInterface
        public String printPdf(String fileName, String base64) {
            final byte[] pdf = Base64.decode(base64, Base64.DEFAULT);
            runOnUiThread(() -> {
                PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
                PrintDocumentAdapter adapter = new PrintDocumentAdapter() {
                    @Override
                    public void onLayout(PrintAttributes oldA, PrintAttributes newA, CancellationSignal cancel,
                                         LayoutResultCallback cb, Bundle extras) {
                        if (cancel.isCanceled()) { cb.onLayoutCancelled(); return; }
                        cb.onLayoutFinished(new PrintDocumentInfo.Builder(fileName)
                                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true);
                    }

                    @Override
                    public void onWrite(PageRange[] pages, ParcelFileDescriptor dest, CancellationSignal cancel,
                                        WriteResultCallback cb) {
                        try (OutputStream os = new FileOutputStream(dest.getFileDescriptor())) {
                            os.write(pdf);
                            cb.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                        } catch (Exception e) {
                            cb.onWriteFailed(e.getMessage());
                        }
                    }
                };
                try {
                    pm.print(fileName, adapter, null);
                } catch (Exception e) {
                    // Pas de service d'impression : on propose d'ouvrir / partager le PDF
                    exportBytes(fileName, "application/pdf", pdf);
                }
            });
            return "ok";
        }

        private String exportBytes(String fileName, String mimeType, byte[] bytes) {
            String savedMsg = "";
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentResolver cr = getContentResolver();
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/ODelices");
                    Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (uri != null) {
                        try (OutputStream os = cr.openOutputStream(uri)) {
                            os.write(bytes);
                        }
                        savedMsg = "Enregistré dans Téléchargements/ODelices";
                    }
                }
            } catch (Exception e) {
                savedMsg = "";
            }

            try {
                File dir = new File(getCacheDir(), "exports");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(bytes);
                }
                Uri shareUri = FileProvider.getUriForFile(MainActivity.this,
                        getPackageName() + ".fileprovider", f);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(mimeType);
                send.putExtra(Intent.EXTRA_STREAM, shareUri);
                send.putExtra(Intent.EXTRA_SUBJECT, fileName);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                final String msg = savedMsg;
                runOnUiThread(() -> {
                    if (!msg.isEmpty()) Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(shareUri, mimeType);
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent chooser = Intent.createChooser(send, "Ouvrir ou envoyer " + fileName);
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{view});
                    startActivity(chooser);
                });
                return "ok";
            } catch (Exception e) {
                return savedMsg.isEmpty() ? "Erreur : " + e.getMessage() : "ok";
            }
        }
    }
}
