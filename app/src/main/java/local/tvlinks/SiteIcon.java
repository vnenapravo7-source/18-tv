package local.tvlinks;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class SiteIcon {
    private static final int LIMIT = 128 * 1024;
    private static final String SECOND_FAVICON = "https://sex-studentki.live/favicon.ico";

    static Bitmap load() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(SECOND_FAVICON).toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (data.size() + count > LIMIT) return null;
                    data.write(buffer, 0, count);
                }
                return decode(data.toByteArray());
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth > 0 && bounds.outWidth <= 256 && bounds.outHeight > 0 && bounds.outHeight <= 256) {
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        }
        if (data.length < 22) return null;
        ByteBuffer bytes = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int frames = Short.toUnsignedInt(bytes.getShort(4));
        if (bytes.getShort(0) != 0 || bytes.getShort(2) != 1 || frames <= 0 || frames > (data.length - 6) / 16) return null;
        int best = 0;
        Bitmap icon = null;
        for (int i = 0; i < frames; i++) {
            int entry = 6 + 16 * i;
            int width = Byte.toUnsignedInt(bytes.get(entry));
            int height = Byte.toUnsignedInt(bytes.get(entry + 1));
            width = width == 0 ? 256 : width;
            height = height == 0 ? 256 : height;
            int area = width * height;
            int length = bytes.getInt(entry + 8);
            int offset = bytes.getInt(entry + 12);
            if (area <= best || length < 8 || offset < 6 + 16 * frames || offset > data.length - length) continue;
            Bitmap frame = null;
            if (bytes.getInt(offset) == 0x474e5089) {
                BitmapFactory.decodeByteArray(data, offset, length, bounds);
                if (bounds.outWidth == width && bounds.outHeight == height) frame = BitmapFactory.decodeByteArray(data, offset, length);
            } else if (length >= 40 && bytes.getInt(offset) == 40
                    && bytes.getInt(offset + 4) == width && bytes.getInt(offset + 8) == height * 2
                    && bytes.getShort(offset + 14) == 32 && bytes.getInt(offset + 16) == 0
                    && length - 40 >= area * 4) {
                int[] pixels = new int[area];
                for (int y = 0; y < height; y++) {
                    int row = offset + 40 + (height - 1 - y) * width * 4;
                    for (int x = 0; x < width; x++) pixels[y * width + x] = bytes.getInt(row + x * 4);
                }
                frame = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
            }
            if (frame != null) {
                best = area;
                icon = frame;
            }
        }
        return icon;
    }
}
