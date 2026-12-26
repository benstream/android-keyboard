package benboard.keyboardbox;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.widget.EditText;
import android.widget.LinearLayout;

public class BoxActivity extends Activity {
    private EditText box;
    private boolean reported;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        box = new EditText(this);
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { Log.i("KBBOX", "text=" + s); }
        });
        layout.addView(box, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 400));
        setContentView(layout);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || reported) return;
        reported = true;
        box.post(() -> {
            int[] at = new int[2];
            box.getLocationOnScreen(at);
            Log.i("KBBOX", "ready " + (at[0] + box.getWidth() / 2) + " " + (at[1] + box.getHeight() / 2));
        });
    }
}
