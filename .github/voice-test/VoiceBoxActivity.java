package benboard.voicebox;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import org.json.JSONObject;

/** Text boxes to dictate into. Writes everything that happens in them to the log. Test only. */
public class VoiceBoxActivity extends Activity {
    private static final String PAGE = "<!doctype html><meta name=viewport content='width=device-width'>"
            + "<textarea id=t rows=6 style='width:95%;font-size:20px'></textarea>"
            + "<textarea id=o rows=2 style='width:95%;font-size:20px'>Other </textarea><script>"
            + "const t=document.getElementById('t'),o=document.getElementById('o');"
            + "o.addEventListener('input',()=>B.log('other',o.value));"
            + "function send(){if(t.value){B.log('sent',t.value);t.value='';B.log('text','')}}"
            + "t.addEventListener('input',()=>B.log('text',t.value));"
            + "t.addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();send()}});"
            + "t.addEventListener('beforeinput',e=>{if(e.inputType==='insertLineBreak'||e.inputType==='insertParagraph'){e.preventDefault();send()}});"
            + "</script>";

    private EditText box, line, password;
    private WebView web;

    public class Bridge {
        @JavascriptInterface
        public void log(String kind, String text) { VoiceBoxActivity.log(kind, text); }
    }

    private static void log(String kind, String text) {
        Log.i("VOICEBOX", kind + " " + JSONObject.quote(text));
    }

    private EditText addBox(LinearLayout layout, final String name, int type) {
        final EditText edit = new EditText(this);
        edit.setHint(name);
        edit.setInputType(type);
        edit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { log(s.toString().startsWith("Other") ? "other" : "text", s.toString()); }
        });
        layout.addView(edit);
        return edit;
    }

    private void send(EditText edit) {
        if (edit.length() == 0) return;
        log("sent", edit.getText().toString());
        edit.setText("");
    }

    private void focus(View view) {
        view.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(view, 0);
    }

    private final BroadcastReceiver commands = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String command = intent.getStringExtra("do");
            String text = intent.hasExtra("text") ? new String(Base64.decode(intent.getStringExtra("text"), 0)) : "";
            int position = intent.getIntExtra("position", 0);
            View view = web != null ? web : getCurrentFocus();
            log("command", command);
            if (command.equals("restart")) {
                getSystemService(InputMethodManager.class).restartInput(view);
            } else if (web != null) {
                String quoted = JSONObject.quote(text);
                if (command.equals("send")) js("send()");
                if (command.equals("set")) js("t.value=" + quoted + ";t.setSelectionRange(t.value.length,t.value.length);B.log('text',t.value)");
                if (command.equals("cursor")) js("t.setSelectionRange(" + position + "," + position + ")");
                if (command.equals("other")) js("o.focus();o.setSelectionRange(6,6)");
                if (command.equals("read")) js("B.log('field',o.value)");
                if (command.equals("focus")) { web.requestFocus(); js("t.focus()"); focus(web); }
            } else {
                if (command.equals("other")) { line.setText("Other "); focus(line); line.setSelection(6); }
                if (command.equals("read")) log("field", line.getText().toString());
                if (command.equals("focus")) focus(text.equals("line") ? line : text.equals("password") ? password : box);
                EditText edit = (EditText) getCurrentFocus();
                if (command.equals("send")) send(edit);
                if (command.equals("set")) { edit.setText(text); edit.setSelection(text.length()); }
                if (command.equals("cursor")) edit.setSelection(position);
            }
        }
    };

    private void js(String code) { web.evaluateJavascript(code, null); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        setContentView(layout);
        if (getIntent().getBooleanExtra("web", false)) {
            web = new WebView(this);
            web.getSettings().setJavaScriptEnabled(true);
            web.addJavascriptInterface(new Bridge(), "B");
            web.loadDataWithBaseURL("https://voicebox.invalid/", PAGE, "text/html", "utf-8", null);
            layout.addView(web, new LinearLayout.LayoutParams(-1, 900));
        } else {
            int text = InputType.TYPE_CLASS_TEXT;
            box = addBox(layout, "box", text | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            line = addBox(layout, "line", text | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            line.setImeOptions(EditorInfo.IME_ACTION_SEND);
            line.setOnEditorActionListener((v, action, event) -> { send(line); return true; });
            password = addBox(layout, "password", text | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        registerReceiver(commands, new IntentFilter("benboard.voicebox.DO"), Context.RECEIVER_EXPORTED);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(commands);
        super.onDestroy();
    }
}
