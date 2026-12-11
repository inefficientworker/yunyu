package cn.edu.szpu.istudy.pan.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Separate-process provider; deliberately reports SIZE=0 for nonempty files and pipes. */
public class ZeroSizeDocumentProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "application/octet-stream"; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        String[] columns = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            row[i] = OpenableColumns.DISPLAY_NAME.equals(columns[i]) ? uri.getLastPathSegment() + ".bin" : 0L;
        }
        if ("slow".equals(uri.getLastPathSegment())) {
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.SIZE.equals(columns[i])) row[i] = (long)payload().length;
            }
        }
        cursor.addRow(row);
        return cursor;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        byte[] bytes = "empty".equals(uri.getLastPathSegment()) ? new byte[0] : payload();
        try {
            if ("pipe".equals(uri.getLastPathSegment()) || "slow".equals(uri.getLastPathSegment())) {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                new Thread(() -> {
                    try (ParcelFileDescriptor.AutoCloseOutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                        for (int offset = 0; offset < bytes.length; offset += 8192) {
                            out.write(bytes, offset, Math.min(8192, bytes.length - offset));
                            if ("slow".equals(uri.getLastPathSegment())) {
                                try { Thread.sleep(100); } catch (InterruptedException ignored) { return; }
                            }
                        }
                    } catch (IOException ignored) { }
                }).start();
                return pipe[0];
            }
            File file = new File(getContext().getCacheDir(), "zero-size-" + uri.getLastPathSegment());
            try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException error) { throw new FileNotFoundException(error.toString()); }
    }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    public static byte[] payload() {
        byte[] bytes = new byte[524359];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte)(i % 251);
        return bytes;
    }
}
