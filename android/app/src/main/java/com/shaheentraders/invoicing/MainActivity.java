package com.shaheentraders.invoicing;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PdfPrint;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * The whole app: the web files from assets/www in a WebView, plus a small
 * bridge so the book is kept in a real file in a folder on the phone, and so
 * printing and WhatsApp work through Android itself rather than the browser.
 */
public class MainActivity extends Activity {

    private static final String FOLDER = "ShaheenTraders";
    private static final String BOOK = "shaheen-traders.json";
    private static final int PICK_FILE = 101;

    private WebView web;
    private ValueCallback<Uri[]> pendingFilePick;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          /* localStorage stays as the cache */
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        web.setWebViewClient(new WebViewClient());

        /* so Setup > Restore backup can open a file */
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (pendingFilePick != null) { pendingFilePick.onReceiveValue(null); }
                pendingFilePick = callback;
                try {
                    Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setType("*/*");
                    startActivityForResult(Intent.createChooser(pick, "Choose a backup file"), PICK_FILE);
                    return true;
                } catch (Exception e) {
                    pendingFilePick = null;
                    return false;
                }
            }
        });

        web.addJavascriptInterface(new Bridge(), "ShaheenStore");
        setContentView(web);
        web.loadUrl("file:///android_asset/www/index.html");
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_FILE) {
            Uri[] picked = null;
            if (result == RESULT_OK && data != null && data.getData() != null) {
                picked = new Uri[]{ data.getData() };
            }
            if (pendingFilePick != null) { pendingFilePick.onReceiveValue(picked); }
            pendingFilePick = null;
            return;
        }
        super.onActivityResult(request, result, data);
    }

    /** The app's own folder on the phone: the book and its backups live here. */
    private File folder() {
        File base = getExternalFilesDir(null);
        if (base == null) { base = getFilesDir(); }
        File dir = new File(base, FOLDER);
        if (!dir.exists()) { dir.mkdirs(); }
        return dir;
    }

    private File bookFile() {
        return new File(folder(), BOOK);
    }

    private static String readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[(int) f.length()];
            int read = 0;
            while (read < buf.length) {
                int n = in.read(buf, read, buf.length - read);
                if (n < 0) { break; }
                read += n;
            }
            return new String(buf, 0, read, Charset.forName("UTF-8"));
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    private static void writeAll(File f, String text) throws Exception {
        FileOutputStream out = new FileOutputStream(f, false);
        try {
            out.write(text.getBytes(Charset.forName("UTF-8")));
            out.flush();
        } finally {
            try { out.close(); } catch (Exception ignored) { }
        }
    }

    private void toast(final String message) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /* ---------------- printing ---------------- */

    private PrintAttributes a5() {
        return new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A5)
                .setResolution(new PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build();
    }

    private void printNow() {
        try {
            PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
            PrintDocumentAdapter adapter = web.createPrintDocumentAdapter("Shaheen Traders invoice");
            manager.print("Shaheen Traders invoice", adapter, a5());
        } catch (Exception e) {
            toast("Printing is not available on this phone");
        }
    }

    /* ---------------- sharing ---------------- */

    private void sharePdfNow(final String fileName, final String message, final String phone) {
        try {
            File shared = new File(getCacheDir(), "shared");
            if (!shared.exists()) { shared.mkdirs(); }
            final File out = new File(shared, fileName.endsWith(".pdf") ? fileName : fileName + ".pdf");

            new PdfPrint(a5()).write(web.createPrintDocumentAdapter("invoice"), out, new PdfPrint.Result() {
                @Override public void done(final File file) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { sendPdf(file, message, phone); }
                    });
                }
                @Override public void failed() {
                    toast("Could not make the PDF — use Print / PDF instead");
                }
            });
        } catch (Exception e) {
            toast("Could not make the PDF — use Print / PDF instead");
        }
    }

    private void sendPdf(File file, String message, String phone) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/pdf");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            if (message != null && message.length() > 0) {
                send.putExtra(Intent.EXTRA_TEXT, message);
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            /* straight into WhatsApp when it is installed, otherwise the sheet */
            Intent chooser;
            try {
                getPackageManager().getPackageInfo("com.whatsapp", 0);
                send.setPackage("com.whatsapp");
                chooser = send;
            } catch (Exception noWhatsApp) {
                send.setPackage(null);
                chooser = Intent.createChooser(send, "Send invoice");
            }
            startActivity(chooser);
        } catch (Exception e) {
            toast("Could not open the share sheet");
        }
    }

    /* ---------------- the bridge the web app talks to ---------------- */

    private class Bridge {

        @JavascriptInterface
        public String read() {
            try {
                File f = bookFile();
                if (!f.exists()) { return ""; }
                return readAll(f);
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean write(String json) {
            try {
                writeAll(bookFile(), json == null ? "" : json);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public String path() {
            try {
                return bookFile().getAbsolutePath();
            } catch (Exception e) {
                return "";
            }
        }

        /** Backup: into the phone's Downloads folder, where it is easy to find. */
        @JavascriptInterface
        public String exportFile(String name, String text) {
            String safe = (name == null || name.length() == 0) ? "shaheen-traders-backup.json" : name;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, safe);
                    values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                    Uri item = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (item != null) {
                        OutputStream out = getContentResolver().openOutputStream(item);
                        if (out != null) {
                            out.write(text.getBytes(Charset.forName("UTF-8")));
                            out.flush();
                            out.close();
                            return "Downloads/" + FOLDER + "/" + safe;
                        }
                    }
                } catch (Exception e) {
                    /* fall through to the app's own folder */
                }
            }
            try {
                File out = new File(folder(), safe);
                writeAll(out, text);
                return out.getAbsolutePath();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void printPage() {
            runOnUiThread(new Runnable() {
                @Override public void run() { printNow(); }
            });
        }

        @JavascriptInterface
        public void sharePdf(final String fileName, final String message, final String phone) {
            runOnUiThread(new Runnable() {
                @Override public void run() { sharePdfNow(fileName, message, phone); }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
