package com.galaxyswitchos.com;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.DocumentsContract.Document;

/** Synthetic read-only ROM directory used only by the instrumentation APK. */
public final class FixtureRomProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "vnd.android.document/directory"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        String[] columns = projection != null ? projection : new String[] {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
        };
        MatrixCursor cursor = new MatrixCursor(columns);
        if ("children".equals(uri.getLastPathSegment())) {
            for (String name : new String[] { "First", "Second" }) {
                Object[] row = new Object[columns.length];
                for (int i = 0; i < columns.length; i++) {
                    if (Document.COLUMN_DOCUMENT_ID.equals(columns[i])) row[i] = name;
                    else if (Document.COLUMN_DISPLAY_NAME.equals(columns[i])) row[i] = name + ".nes";
                    else if (Document.COLUMN_MIME_TYPE.equals(columns[i])) row[i] = "application/octet-stream";
                }
                cursor.addRow(row);
            }
        }
        return cursor;
    }
}
