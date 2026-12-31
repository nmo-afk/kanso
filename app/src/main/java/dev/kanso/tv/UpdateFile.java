package dev.kanso.tv;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Only the one private update APK may be served, read-only, via a temporary URI grant. */
public final class UpdateFile extends ContentProvider {
    static final Uri URI = Uri.parse("content://dev.kanso.tv.update/kanso.apk");
    static final String APK_TYPE = "application/vnd.android.package-archive";

    @Override public boolean onCreate() { return true; }

    private File checked(Uri uri) {
        if (!URI.equals(uri) || getContext() == null) throw new IllegalArgumentException("Unknown update URI");
        return Updater.file(getContext());
    }

    @Override public String getType(Uri uri) {
        checked(uri);
        return APK_TYPE;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File apk = checked(uri);
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(projection);
        Object[] row = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(projection[i])) row[i] = "kanso.apk";
            else if (OpenableColumns.SIZE.equals(projection[i])) row[i] = apk.length();
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(checked(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
