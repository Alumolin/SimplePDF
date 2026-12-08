package org.local.simplepdf;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.regex.Pattern;

public final class SnapshotProvider extends ContentProvider {
    static final String DIRECTORY = "pdf-snapshots";
    private static final Pattern SNAPSHOT_NAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png");

    static boolean isSnapshotName(String name) {
        return name != null && SNAPSHOT_NAME.matcher(name).matches();
    }

    @Override public boolean onCreate() { return true; }

    private File findSnapshot(Uri uri) {
        String name = uri.getLastPathSegment();
        if (uri.getPathSegments().size() != 1 || !isSnapshotName(name)) return null;
        File file = new File(new File(getContext().getCacheDir(), DIRECTORY), name);
        return file.isFile() ? file : null;
    }

    @Override public String getType(Uri uri) {
        return findSnapshot(uri) == null ? null : "image/png";
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = findSnapshot(uri);
        if (file == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] args, String sortOrder) {
        String[] requested = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        File file = findSnapshot(uri);
        ArrayList<String> columns = new ArrayList<>();
        ArrayList<Object> values = new ArrayList<>();
        for (String column : requested) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) {
                columns.add(column);
                values.add("PDF-snapshot.png");
            } else if (OpenableColumns.SIZE.equals(column)) {
                columns.add(column);
                values.add(file == null ? null : file.length());
            }
        }
        MatrixCursor cursor = new MatrixCursor(columns.toArray(new String[0]));
        if (file != null) cursor.addRow(values);
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
