package io.github.krotname.routezone;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONObject;

/** Configuration only. There are no scheduled jobs in the application. */
public final class MainActivity extends Activity {
    private final boolean ru = Locale.getDefault().getLanguage().equals("ru");
    private LinearLayout content;
    private TextView status;
    private EditText domains;
    private boolean busy;
    private String tr(String en, String other) { return ru ? other : en; }
    private int px(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xfff1f6f5);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(24),px(24),px(24),px(24));
        scroll.addView(content);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(i.left,i.top,i.right,i.bottom);
            return insets;
        });
        setContentView(scroll);
        label("RouteZone",34,true);
        label(tr("Chrome time zone on your home Wi-Fi","Часовой пояс Chrome в домашней сети"),18,false);
        status = label(tr("Tap Check status to read the local worker.","Нажмите «Проверить статус» для связи со службой."),16,true);
        status.setBackground(panel(0xffd3eee8));
        status.setPadding(px(16),px(16),px(16),px(16));
        button(tr("Check status","Проверить статус"),false,v->command("status"));
        label(tr("Proxied domains","Домены за прокси"),20,true);
        label(tr("Enter domains already routed through the same exit. Subdomains are included. Other tabs keep Android time.",
                "Укажите домены с общим выходом через прокси. Поддомены включены. Другие вкладки сохранят пояс Android."),15,false);
        domains = new EditText(this);
        domains.setHint("example.com");
        domains.setMinLines(2);
        domains.setTextSize(17);
        domains.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        domains.setText(getPreferences(0).getString("domains",""));
        domains.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        content.addView(domains);
        button(tr("Use this Wi-Fi","Запомнить эту сеть"),true,v->configure());
        button(tr("Resume saved settings","Включить с сохранёнными настройками"),false,v->command("resume"));
        button(tr("Disable and remove startup","Остановить и убрать автозапуск"),false,v->command("disable"));
        label(tr("Requires Magisk. The local worker checks Chrome only in the foreground at home. Disable before uninstalling.",
                "Нужен Magisk. Служба проверяет Chrome только дома, пока браузер на экране. Перед удалением отключите службу."),14,false);
        label(tr("Exit checks contact cleanip.io, ipinfo.io and ipwho.is. They receive your exit IP. Tab addresses stay on the device.",
                "Для проверки выхода cleanip.io, ipinfo.io и ipwho.is получают ваш внешний IP. Адреса вкладок им не передаются."),14,false);
    }

    private GradientDrawable panel(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(14));
        return bg;
    }

    private TextView label(String text, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(0xff163b40);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setPadding(0,px(6),0,px(12));
        content.addView(view);
        return view;
    }

    private void button(String text, boolean primary, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xffffffff : 0xff11544d);
        b.setBackground(panel(primary ? 0xff126555 : 0xffe2edeb));
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
        p.setMargins(0,px(8),0,px(4));
        content.addView(b,p);
    }

    private void configure() {
        final String names;
        try { names = String.join("\n",Domains.parse(domains.getText().toString())); }
        catch (IllegalArgumentException ex) {
            domains.setError(tr("Enter hostnames only, one per line","Введите домены без ссылок, по одному на строку"));
            return;
        }
        new AlertDialog.Builder(this).setTitle(tr("Set home network?","Сохранить домашнюю сеть?"))
            .setMessage(tr("Save the current gateway, enable startup through Magisk and allow local Chrome debugging for time zones?",
                    "Сохранить текущий шлюз, включить автозапуск через Magisk и разрешить локальную отладку Chrome для смены пояса?"))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,i)->command("apply",names)).show();
    }

    private String run(String action, String names) throws Exception {
        String data = Base64.encodeToString(names.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
        Process p = new ProcessBuilder("su","-c","/system/bin/sh -s -- "+action+" '"+data+"'")
                .redirectErrorStream(true).start();
        try (OutputStream out=p.getOutputStream(); InputStream in=getAssets().open("control.sh")) {
            in.transferTo(out);
        }
        String value = new String(p.getInputStream().readNBytes(2048), StandardCharsets.UTF_8).trim();
        if (p.waitFor()!=0) throw new IOException(value.equals("managed") ? "managed" : "control");
        return value;
    }

    private String describe(String value) throws Exception {
        if (value.equals("disabled")) return tr("Disabled","Отключено");
        if (value.equals("stopped")) return tr("Stopped. Resume saved settings.","Остановлено. Включите с сохранёнными настройками.");
        JSONObject s = new JSONObject(value);
        switch(s.getString("status")) {
            case "idle-away": return tr("Paused outside home Wi-Fi","Пауза вне домашней сети");
            case "idle-chrome": return tr("Waiting for Chrome at home","Домашняя сеть. Ожидаю Chrome");
            case "running": return s.getString("zone") + tr(" · tabs "," · вкладок ") + s.getInt("active");
            case "waiting-zone": return tr("Verifying exit time zone","Проверка пояса выхода");
            default: return tr("Waiting for Chrome","Ожидаю Chrome");
        }
    }

    private void command(String action) { command(action,""); }
    private void command(String action, String names) {
        if (busy) return;
        busy=true;
        status.setText(tr("Checking…","Проверяю…"));
        new Thread(()->{
            String result;
            try {
                String value=run(action,names);
                if (action.equals("apply")) getPreferences(0).edit().putString("domains",names).apply();
                result = action.equals("status") ? describe(value) : action.equals("disable") ?
                    describe(run("status","")) : tr("Startup enabled. Check status.","Автозапуск включён. Проверьте статус.");
            } catch (Exception e) {
                result = "managed".equals(e.getMessage()) ? tr("Managed rules installed. Use Resume.","Правила заданы отдельно. Включите с сохранёнными настройками.") :
                    tr("Check Magisk, Chrome and your Wi-Fi connection.","Проверьте Magisk, Chrome и подключение к Wi-Fi.");
            }
            String message=result;
            runOnUiThread(()->{busy=false;status.setText(message);});
        },"configuration").start();
    }
}
