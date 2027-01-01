package android.print;

import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;

import java.io.File;

/**
 * Turns a WebView's print adapter into a PDF file.
 *
 * It lives in android.print because PrintDocumentAdapter's result callbacks
 * cannot be subclassed from any other package — their constructors are
 * package-private. Nothing else in the app belongs here.
 */
public class PdfPrint {

    public interface Result {
        void done(File file);
        void failed();
    }

    private final PrintAttributes attributes;

    public PdfPrint(PrintAttributes attributes) {
        this.attributes = attributes;
    }

    public void write(final PrintDocumentAdapter adapter, final File out, final Result result) {
        try {
            adapter.onLayout(null, attributes, null, new PrintDocumentAdapter.LayoutResultCallback() {
                @Override
                public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                    try {
                        final ParcelFileDescriptor fd = ParcelFileDescriptor.open(out,
                                ParcelFileDescriptor.MODE_READ_WRITE
                                        | ParcelFileDescriptor.MODE_CREATE
                                        | ParcelFileDescriptor.MODE_TRUNCATE);
                        adapter.onWrite(new PageRange[]{PageRange.ALL_PAGES}, fd,
                                new CancellationSignal(),
                                new PrintDocumentAdapter.WriteResultCallback() {
                                    @Override
                                    public void onWriteFinished(PageRange[] pages) {
                                        try { fd.close(); } catch (Exception ignored) { }
                                        if (out.exists() && out.length() > 0) {
                                            result.done(out);
                                        } else {
                                            result.failed();
                                        }
                                    }

                                    @Override
                                    public void onWriteFailed(CharSequence error) {
                                        try { fd.close(); } catch (Exception ignored) { }
                                        result.failed();
                                    }

                                    @Override
                                    public void onWriteCancelled() {
                                        try { fd.close(); } catch (Exception ignored) { }
                                        result.failed();
                                    }
                                });
                    } catch (Exception e) {
                        result.failed();
                    }
                }

                @Override
                public void onLayoutFailed(CharSequence error) {
                    result.failed();
                }

                @Override
                public void onLayoutCancelled() {
                    result.failed();
                }
            }, null);
        } catch (Exception e) {
            result.failed();
        }
    }
}
