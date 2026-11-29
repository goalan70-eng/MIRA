package com.aislebyte.mira.documents;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Runs under the test APK's UID, independently of MIRA and its libraries. */
public final class DocumentShareFixtureActivity extends Activity {
    static final String TEXT = "The synthetic orchard opens on Friday.";
    private static final String PDF = "/sample.pdf";
    private static final String TXT = "/sample.txt";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean pdf = getIntent().getBooleanExtra("pdf", false);
        String path = pdf ? PDF : TXT;
        File file = new File(getCacheDir(), path.substring(1));
        try (FileOutputStream stream = new FileOutputStream(file)) {
            if (pdf) {
                PdfDocument document = new PdfDocument();
                try {
                    PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(600, 400, 1).create());
                    Paint paint = new Paint();
                    paint.setTextSize(20);
                    page.getCanvas().drawText(TEXT, 24, 80, paint);
                    document.finishPage(page);
                    document.writeTo(stream);
                } finally {
                    document.close();
                }
            } else {
                stream.write(TEXT.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException error) {
            throw new IllegalStateException("Unable to write synthetic share fixture", error);
        }
        Uri uri = Uri.parse("content://" + getPackageName() + ".document-fixtures" + path);
        Intent share = new Intent(Intent.ACTION_SEND)
            .setClassName("com.aislebyte.mira", "com.aislebyte.mira.MainActivity")
            .setType(pdf ? "application/pdf" : "text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        share.setClipData(ClipData.newRawUri("Synthetic document", uri));
        startActivity(share);
        finish();
    }

    public static final class Provider extends ContentProvider {
        @Override public boolean onCreate() { return true; }

        @Override public String getType(Uri uri) {
            if (PDF.equals(uri.getPath())) return "application/pdf";
            return TXT.equals(uri.getPath()) ? "text/plain" : null;
        }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (!"r".equals(mode) || getType(uri) == null) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(
                new File(getContext().getCacheDir(), uri.getPath().substring(1)),
                ParcelFileDescriptor.MODE_READ_ONLY
            );
        }

        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
            throw new UnsupportedOperationException();
        }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
            throw new UnsupportedOperationException();
        }
        @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    }
}
