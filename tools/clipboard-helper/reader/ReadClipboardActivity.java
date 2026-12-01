package top.wkbin.filemanager.clipboard;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.util.AtomicFile;
import android.util.Base64;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class ReadClipboardActivity extends Activity {
    private String request;
    private Button read;
    private boolean responded;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        request = getIntent().getStringExtra("request");
        if (request == null || !request.matches("[a-f0-9]{32}")) {
            request = null;
            finish();
            return;
        }
        boolean chinese = Locale.getDefault().getLanguage().equals("zh");
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int spacing = Math.round(20 * getResources().getDisplayMetrics().density);
        content.setPadding(spacing, spacing, spacing, spacing);
        TextView description = new TextView(this);
        description.setText(chinese ? "将当前剪贴板文字发送到已连接的电脑？" :
            "Send the current clipboard text to the connected computer?");
        content.addView(description);
        read = new Button(this);
        read.setText(chinese ? "发送剪贴板文字" : "Send clipboard text");
        read.setEnabled(false);
        read.setOnClickListener(view -> readClipboard());
        content.addView(read);
        Button cancel = new Button(this);
        cancel.setText(chinese ? "取消" : "Cancel");
        cancel.setOnClickListener(view -> { respond("CANCELLED"); finish(); });
        content.addView(cancel);
        setContentView(content);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (read != null) read.setEnabled(focused);
    }

    private void readClipboard() {
        try {
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            byte[] bytes = text == null ? new byte[0] : text.toString().getBytes(StandardCharsets.UTF_8);
            respond(bytes.length > 262144 ? "TOO_LARGE" :
                "OK:" + Base64.encodeToString(bytes, Base64.NO_WRAP));
        } catch (RuntimeException failure) {
            respond("UNAVAILABLE");
        }
        finish();
    }

    private void respond(String result) {
        if (responded || request == null) return;
        responded = true;
        AtomicFile response = new AtomicFile(new File(getCacheDir(), request));
        FileOutputStream output = null;
        try {
            output = response.startWrite();
            output.write(result.getBytes(StandardCharsets.UTF_8));
            response.finishWrite(output);
        } catch (IOException failure) {
            if (output != null) response.failWrite(output);
        }
    }

    @Override protected void onDestroy() {
        if (isFinishing()) respond("CANCELLED");
        super.onDestroy();
    }
}
