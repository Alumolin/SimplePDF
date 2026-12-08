package org.local.simplepdf;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ReaderActivity extends Activity {
    private static final int PICK_PDF = 1;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // Only the worker accesses the renderer.
    private PdfRenderer renderer;
    private Uri document;
    private int index;
    private int pages;
    private int generation;
    private boolean busy;
    private boolean sharing;
    private Button open, share, previous, next;
    private TextView count, status;
    private PageView pageView;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) setTheme(android.R.style.Theme_Material_NoActionBar);
        int surface = dark ? 0xff242424 : 0xfffafafa;
        getWindow().setStatusBarColor(dark ? 0xff242424 : 0xff394952);
        getWindow().setNavigationBarColor(0xff242424);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(surface);
        open = button("Открыть PDF", "Выбрать PDF", this::pick);
        LinearLayout actions = new LinearLayout(this);
        share = button("Поделиться снимком", "Поделиться снимком видимой части PDF",
                this::shareSnapshot);
        actions.addView(open, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(share, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout content = new FrameLayout(this);
        content.setBackgroundColor(dark ? 0xff171717 : 0xffe2e5e7);
        pageView = new PageView();
        content.addView(pageView, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(20), dp(20), dp(20), dp(20));
        status.setTextSize(17);
        content.addView(status, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        previous = button("‹", "Предыдущая страница", () -> move(-1));
        next = button("›", "Следующая страница", () -> move(1));
        previous.setTextSize(28);
        next.setTextSize(28);
        count = new TextView(this);
        count.setGravity(Gravity.CENTER);
        count.setTextSize(16);
        navigation.addView(previous, new LinearLayout.LayoutParams(dp(72), -2));
        navigation.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        navigation.addView(next, new LinearLayout.LayoutParams(dp(72), -2));
        root.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        showStatus("Выберите PDF, чтобы начать чтение");
        updateControls();
        if (state != null && state.getString("document") != null) {
            load(Uri.parse(state.getString("document")), state.getInt("page"));
        } else if (Intent.ACTION_VIEW.equals(getIntent().getAction()) && getIntent().getData() != null) {
            load(getIntent().getData(), 0);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button button(String title, String description, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setContentDescription(description);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        try {
            startActivityForResult(intent, PICK_PDF);
        } catch (android.content.ActivityNotFoundException error) {
            android.widget.Toast.makeText(this, "Нет системного приложения для выбора файлов",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_PDF && result == RESULT_OK && data != null && data.getData() != null) {
            load(data.getData(), 0);
        }
    }

    private void load(Uri uri, int requestedPage) {
        if (!"content".equals(uri.getScheme())) {
            android.widget.Toast.makeText(this, "Выберите PDF через кнопку «Открыть PDF»",
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        document = uri;
        index = requestedPage;
        pages = 0;
        busy = true;
        int ticket = ++generation;
        pageView.display(null);
        showStatus("Открываю PDF…");
        updateControls();
        worker.execute(() -> {
            closeDocument();
            try {
                renderer = openDocument(uri);
                int size = renderer.getPageCount();
                if (size == 0) throw new IOException("Empty PDF");
                drawPage(Math.max(0, Math.min(requestedPage, size - 1)), size, ticket);
            } catch (SecurityException error) {
                fail(ticket, "PDF защищён паролем или доступ к файлу недоступен.");
            } catch (IOException | RuntimeException error) {
                fail(ticket, "Не удалось открыть PDF. Проверьте файл.");
            }
        });
    }

    private PdfRenderer openDocument(Uri uri) throws IOException {
        ParcelFileDescriptor source = getContentResolver().openFileDescriptor(uri, "r");
        if (source == null) throw new IOException("No file descriptor");
        try {
            return new PdfRenderer(source);
        } catch (IllegalArgumentException nonSeekable) {
            source.close();
        } catch (IOException | RuntimeException error) {
            source.close();
            throw error;
        }

        File temporary = File.createTempFile("document-", ".pdf", getCacheDir());
        try {
            try (InputStream input = getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IOException("No PDF stream");
                byte[] buffer = new byte[65536];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                    output.write(buffer, 0, size);
                }
            }
            ParcelFileDescriptor copy = ParcelFileDescriptor.open(temporary,
                    ParcelFileDescriptor.MODE_READ_ONLY);
            try {
                return new PdfRenderer(copy);
            } catch (IOException | RuntimeException error) {
                copy.close();
                throw error;
            }
        } finally {
            temporary.delete();
        }
    }

    private void shareSnapshot() {
        final Bitmap snapshot;
        try {
            snapshot = pageView.snapshot();
            if (snapshot == null) return;
        } catch (OutOfMemoryError error) {
            Toast.makeText(this, "Недостаточно памяти для снимка.", Toast.LENGTH_SHORT).show();
            return;
        }

        sharing = true;
        updateControls();
        worker.execute(() -> {
            File directory = new File(getCacheDir(), SnapshotProvider.DIRECTORY);
            File file = new File(directory, UUID.randomUUID() + ".png");
            boolean saved = false;
            try {
                if (!directory.isDirectory() && !directory.mkdirs()) {
                    throw new IOException("Cannot create snapshot directory");
                }
                deleteExpiredSnapshots(directory);
                try (FileOutputStream output = new FileOutputStream(file)) {
                    if (!snapshot.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        throw new IOException("Cannot encode snapshot");
                    }
                }
                saved = true;
            } catch (IOException | RuntimeException error) {
                file.delete();
            } finally {
                snapshot.recycle();
            }
            boolean ready = saved;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                sharing = false;
                updateControls();
                if (!ready) {
                    Toast.makeText(this, "Не удалось создать снимок.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Uri uri = new Uri.Builder().scheme("content")
                        .authority(getPackageName() + ".snapshots").appendPath(file.getName()).build();
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newUri(getContentResolver(), "Снимок PDF", uri));
                try {
                    startActivity(Intent.createChooser(send, "Поделиться снимком PDF"));
                } catch (android.content.ActivityNotFoundException error) {
                    Toast.makeText(this, "Нет приложения для отправки PNG.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void deleteExpiredSnapshots(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000;
        for (File file : files) {
            if (SnapshotProvider.isSnapshotName(file.getName()) && file.lastModified() < cutoff) {
                file.delete();
            }
        }
    }

    private void move(int direction) {
        int target = index + direction;
        if (busy || target < 0 || target >= pages) return;
        busy = true;
        int ticket = ++generation;
        int size = pages;
        updateControls();
        worker.execute(() -> drawPage(target, size, ticket));
    }

    private void drawPage(int target, int size, int ticket) {
        Bitmap image = null;
        try (PdfRenderer.Page page = renderer.openPage(target)) {
            double ratio = Math.min(3200.0 / Math.max(page.getWidth(), page.getHeight()),
                    Math.sqrt(4_000_000.0 / ((double) page.getWidth() * page.getHeight())));
            int width = Math.max(1, (int) (page.getWidth() * ratio));
            int height = Math.max(1, (int) (page.getHeight() * ratio));
            image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            image.eraseColor(Color.WHITE);
            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        } catch (RuntimeException | OutOfMemoryError error) {
            if (image != null) image.recycle();
            fail(ticket, "Не удалось отобразить страницу.");
            return;
        }
        Bitmap rendered = image;
        runOnUiThread(() -> {
            if (generation != ticket) {
                rendered.recycle();
                return;
            }
            index = target;
            pages = size;
            busy = false;
            status.setVisibility(View.GONE);
            pageView.display(rendered);
            updateControls();
        });
    }

    private void fail(int ticket, String message) {
        closeDocument();
        runOnUiThread(() -> {
            if (generation != ticket) return;
            document = null;
            pages = 0;
            busy = false;
            pageView.display(null);
            showStatus(message);
            updateControls();
        });
    }

    private void closeDocument() {
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private void updateControls() {
        share.setEnabled(!busy && !sharing && pages > 0);
        previous.setEnabled(!busy && index > 0 && pages > 0);
        next.setEnabled(!busy && index + 1 < pages);
        count.setText(pages > 0 ? (index + 1) + " / " + pages : "");
        if (pages > 0) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (document != null) {
            state.putString("document", document.toString());
            state.putInt("page", index);
        }
    }

    @Override protected void onDestroy() {
        generation++;
        if (pageView != null) pageView.display(null);
        worker.execute(this::closeDocument);
        worker.shutdown();
        super.onDestroy();
    }

    private final class PageView extends View {
        private final RectF bounds = new RectF();
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final ScaleGestureDetector scaleGesture;
        private final GestureDetector gestures;
        private Bitmap image;
        private float zoom = 1, left, top;
        private boolean multiTouch;

        PageView() {
            super(ReaderActivity.this);
            scaleGesture = new ScaleGestureDetector(ReaderActivity.this,
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    zoomTo(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            });
            scaleGesture.setQuickScaleEnabled(false);
            gestures = new GestureDetector(ReaderActivity.this,
                    new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent event) { return true; }

                @Override public boolean onScroll(MotionEvent first, MotionEvent last,
                                                  float dx, float dy) {
                    if (!multiTouch && zoom > 1) {
                        left -= dx;
                        top -= dy;
                        constrain();
                        invalidate();
                    }
                    return true;
                }

                @Override public boolean onDoubleTap(MotionEvent event) {
                    zoomTo(zoom > 1 ? 1 : 2.5f, event.getX(), event.getY());
                    return true;
                }

                @Override public boolean onFling(MotionEvent first, MotionEvent last,
                                                 float vx, float vy) {
                    if (first == null || multiTouch || zoom > 1) return false;
                    float dx = last.getX() - first.getX();
                    float dy = last.getY() - first.getY();
                    if (Math.abs(dx) < dp(48) || Math.abs(dx) <= Math.abs(dy)) return false;
                    move(dx < 0 ? 1 : -1);
                    return true;
                }
            });
        }

        void display(Bitmap bitmap) {
            image = bitmap;
            zoom = 1;
            constrain();
            invalidate();
        }

        private float fit() {
            return Math.min((float) getWidth() / image.getWidth(),
                    (float) getHeight() / image.getHeight());
        }

        private void zoomTo(float requested, float x, float y) {
            float newZoom = Math.max(1, Math.min(5, requested));
            float factor = newZoom / zoom;
            left = x - (x - left) * factor;
            top = y - (y - top) * factor;
            zoom = newZoom;
            constrain();
            invalidate();
        }

        private void constrain() {
            if (image == null) return;
            float scale = fit() * zoom;
            left = constrainAxis(left, getWidth(), image.getWidth() * scale);
            top = constrainAxis(top, getHeight(), image.getHeight() * scale);
        }

        private float constrainAxis(float origin, float viewSize, float imageSize) {
            if (imageSize <= viewSize) return (viewSize - imageSize) / 2;
            return Math.max(viewSize - imageSize, Math.min(0, origin));
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            constrain();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (image == null) return;
            pageBounds(bounds);
            canvas.drawBitmap(image, null, bounds, paint);
        }

        private void pageBounds(RectF destination) {
            float scale = fit() * zoom;
            destination.set(left, top, left + image.getWidth() * scale,
                    top + image.getHeight() * scale);
        }

        Bitmap snapshot() {
            if (image == null || getWidth() == 0 || getHeight() == 0) return null;
            RectF page = new RectF();
            pageBounds(page);
            RectF visible = new RectF(page);
            if (!visible.intersect(0, 0, getWidth(), getHeight())) return null;

            Bitmap result = Bitmap.createBitmap((int) Math.ceil(visible.width()),
                    (int) Math.ceil(visible.height()), Bitmap.Config.ARGB_8888);
            result.eraseColor(Color.WHITE);
            Canvas canvas = new Canvas(result);
            canvas.translate(-visible.left, -visible.top);
            canvas.drawBitmap(image, null, page, paint);
            return result;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (image == null) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) multiTouch = false;
            if (event.getPointerCount() > 1) multiTouch = true;
            scaleGesture.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }
    }
}
