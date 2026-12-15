package io.github.krotname.routezone;

import android.app.*;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.LocaleList;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

/** View state belongs to Android. Only committed settings go to private storage. */
public final class MainActivity extends Activity implements Control.Listener {
    private final List<Button> actions = new ArrayList<>();
    private boolean ru, dark;
    private int surface, ink, faint, accent, tint, paper;
    private TextView status, detail;
    private EditText domains;
    private String tr(String en,String other) { return ru ? other : en; }
    private int px(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-1,-2); }

    @Override public void onCreate(Bundle state) {
        Configuration cfg = getResources().getConfiguration();
        ru = cfg.getLocales().get(0).getLanguage().equals("ru");
        int theme = getPreferences(0).getInt("theme",0);
        dark = theme==2 || (theme==0 && cfg.isNightModeActive());
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        surface = dark ? 0xff0d1d21 : 0xfff2f6f6;
        paper   = dark ? 0xff172c30 : 0xffffffff;
        ink     = dark ? 0xffecf7f5 : 0xff102f34;
        faint   = dark ? 0xffb3cdcb : 0xff465f63;
        accent  = dark ? 0xff80e6cc : 0xff0c6055;
        tint    = dark ? 0xff21443f : 0xffdff3ed;
        Window win = getWindow();
        win.setDecorFitsSystemWindows(false);
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        win.getInsetsController().setSystemBarsAppearance(dark ? 0 : bars,bars);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(101);
        scroll.setBackgroundColor(surface);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            int margin = Math.max(0,(v.getWidth()-i.left-i.right-px(1060))/2);
            v.setPadding(i.left+margin,i.top,i.right+margin,i.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout content = column();
        content.setFocusableInTouchMode(true);
        content.setPadding(px(16),px(16),px(16),px(24));
        scroll.addView(content,new FrameLayout.LayoutParams(-1,-2));
        setContentView(scroll);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(header,wrap());
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        LinearLayout.LayoutParams icon = new LinearLayout.LayoutParams(px(40),px(40));
        icon.setMarginEnd(px(12));
        header.addView(logo,icon);
        label(header,"RouteZone",26,ink,true);
        label(content,tr("Chrome time zones on home Wi-Fi","Часовые пояса Chrome в домашней сети"),15,faint,false);
        boolean wide = cfg.screenWidthDp >= 720 && cfg.fontScale <= 1.5f;
        LinearLayout row = column();
        if (wide) row.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(row,wrap());
        LinearLayout left = column(), right = column();
        row.addView(left,wide ? new LinearLayout.LayoutParams(0,-2,1f) : wrap());
        LinearLayout.LayoutParams rightSize = wide ? new LinearLayout.LayoutParams(0,-2,1.1f) : wrap();
        if (wide) rightSize.setMarginStart(px(16));
        row.addView(right,rightSize);
        LinearLayout summary = card(left);
        label(summary,tr("Service","Служба"),15,accent,true);
        status = label(summary,"",20,ink,true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail = label(summary,"",15,faint,false);
        button(summary,tr("Check status","Проверить статус"),false,true,v->command("status",""));
        button(summary,tr("Resume saved settings","Включить с сохранёнными настройками"),false,true,v->command("resume",""));
        button(summary,tr("Disable and remove startup","Остановить и убрать автозапуск"),false,true,v->command("disable",""));
        LinearLayout setup = card(right);
        TextView title = label(setup,tr("Proxied domains","Домены за прокси"),20,ink,true);
        label(setup,tr("One per line. Include only sites using the same exit. Subdomains inherit the rule.",
                "По одному на строку, только сайты с общим выходом. Правило действует и на поддомены."),15,faint,false);
        domains = new EditText(this);
        domains.setId(102);
        title.setLabelFor(102);
        domains.setHint("example.org");
        domains.setMinLines(2);
        domains.setTextSize(17);
        domains.setTextColor(ink);
        domains.setHintTextColor(faint);
        domains.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        domains.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8193)});
        domains.setText(getPreferences(0).getString("domains",""));
        domains.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        setup.addView(domains,wrap());
        button(setup,tr("Use this Wi-Fi","Запомнить эту сеть"),true,true,v->configure());
        label(setup,tr("Magisk required. The worker checks tabs only at home with Chrome in front. Stop it before uninstalling.",
                "Нужен Magisk. Вкладки проверяются только дома, пока Chrome на экране. Перед удалением остановите службу."),14,faint,false);
        LinearLayout options = card(wide ? left : right);
        label(options,tr("Preferences","Настройки"),18,ink,true);
        button(options,tr("Appearance","Оформление"),false,false,v->appearance());
        button(options,tr("Language","Язык")+" · EN / RU",false,false,v->language());
        LinearLayout about = card(right);
        label(about,"RouteZone "+version(),16,ink,true);
        label(about,tr("Tab addresses stay on this phone. Exit checks share your exit IP with cleanip.io, ipinfo.io and ipwho.is.",
                "Адреса вкладок остаются на телефоне. При проверке выхода cleanip.io, ipinfo.io и ipwho.is получают внешний IP."),14,faint,false);
        button(about,tr("Updates on GitHub","Обновления на GitHub"),false,false,v->open("/releases/latest"));
        button(about,tr("Source and help","Код и справка"),false,false,v->open(ru?"/blob/main/README.ru.md":""));
    }

    @Override protected void onStart() { super.onStart(); Control.attach(this); }
    @Override protected void onStop() { Control.detach(this); super.onStop(); }

    private LinearLayout column() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout group = column();
        group.setBackground(panel(paper));
        group.setPadding(px(16),px(12),px(16),px(16));
        LinearLayout.LayoutParams p=wrap();
        p.topMargin=px(12);
        parent.addView(group,p);
        return group;
    }

    private GradientDrawable panel(int color) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(16));
        return bg;
    }

    private TextView label(LinearLayout group,String text,int size,int color,boolean heading) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0,px(5),0,px(5));
        if (heading) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
            view.setAccessibilityHeading(true);
        }
        group.addView(view,wrap());
        return view;
    }

    private void button(LinearLayout group,String text,boolean primary,boolean action,View.OnClickListener listener) {
        Button b=new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMinHeight(px(50));
        b.setPadding(px(12),px(10),px(12),px(10));
        b.setTextColor(primary ? paper : accent);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x408ba6a5),panel(primary ? accent : tint),null));
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams p=wrap();
        p.topMargin=px(8);
        group.addView(b,p);
        if (action) actions.add(b);
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(),0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return ""; }
    }

    private void open(String suffix) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/krotname/ChromeRouteZone"+suffix)));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this,tr("No browser available","Браузер недоступен"),Toast.LENGTH_LONG).show();
        }
    }

    private void appearance() {
        String[] values={tr("System","Как в системе"),tr("Light","Светлое"),tr("Dark","Тёмное")};
        new AlertDialog.Builder(this).setTitle(tr("Appearance","Оформление"))
                .setSingleChoiceItems(values,getPreferences(0).getInt("theme",0),(dialog,index)->{
                    dialog.dismiss();
                    getPreferences(0).edit().putInt("theme",index).apply();
                    recreate();
                }).show();
    }

    private void language() {
        LocaleManager manager = getSystemService(LocaleManager.class);
        LocaleList locales = manager.getApplicationLocales();
        String[] values={tr("System","Как в системе"),"English","Русский"};
        new AlertDialog.Builder(this).setTitle(tr("Language","Язык"))
                .setSingleChoiceItems(values,locales.isEmpty()?0:ru?2:1,(dialog,index)->{
                    dialog.dismiss();
                    manager.setApplicationLocales(LocaleList.forLanguageTags(index==0?"":index==1?"en":"ru"));
                }).show();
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

    private void command(String action,String names) {
        Control.submit(getApplicationContext(),action,names);
    }

    @Override public void render(String value,boolean busy) {
        for (Button b : actions) {
            b.setEnabled(!busy);
            b.setAlpha(busy?0.55f:1f);
        }
        domains.setEnabled(!busy);
        detail.setText(tr("Android time zone","Часовой пояс Android")+" · "+TimeZone.getDefault().getID());
        if (busy) { status.setText(tr("Checking…","Проверяю…")); return; }
        switch (value) {
            case "": status.setText(tr("Check the local service","Проверьте состояние службы")); return;
            case "disabled": status.setText(tr("Disabled","Отключено")); return;
            case "stopped": status.setText(tr("Stopped. Resume saved settings.","Служба остановлена. Включите её с сохранёнными настройками.")); return;
            case "starting": status.setText(tr("Starting. Check status again.","Запуск. Проверьте статус ещё раз.")); return;
            case "managed": status.setText(tr("Managed rules. Resume saved settings.","Правила заданы отдельно. Включите с сохранёнными настройками.")); return;
            case "empty": status.setText(tr("Set your home Wi-Fi first.","Сначала сохраните домашнюю сеть.")); return;
            case "wifi": status.setText(tr("Connect to home Wi-Fi and try again.","Подключитесь к домашней сети и повторите.")); return;
            case "timeout": status.setText(tr("Timed out. Check status before retrying.","Время ожидания истекло. Перед повтором проверьте статус.")); return;
        }
        try {
            JSONObject s = new JSONObject(value);
            String zone = s.optString("zone");
            String message;
            switch(s.getString("status")) {
                case "idle-away": message=tr("Paused outside home Wi-Fi","Пауза вне домашней сети"); break;
                case "idle-chrome": message=tr("At home · waiting for Chrome","Дома · ожидание Chrome"); break;
                case "running": message=tr("Running · tabs adjusted ","Работает · вкладок с заменой ")+s.getInt("active"); break;
                case "waiting-zone": message=tr("Verifying exit time zone","Проверка пояса выхода"); break;
                default: message=tr("Waiting for Chrome","Ожидание Chrome");
            }
            status.setText(message);
            if (!zone.isEmpty()) detail.append(tr("\nLast exit · ","\nПоследний выход · ")+zone);
            detail.append(tr("\nTab scans · ","\nПроверки вкладок · ")+s.getInt("cycles")
                    +tr("\nExit checks · ","\nПроверки выхода · ")+s.getInt("requests"));
            if (s.optInt("retry")>0) detail.append(tr("\nPending tabs · ","\nВкладки в ожидании · ")+s.optInt("retry"));
        } catch (Exception e) {
            status.setText(tr("No confirmation. Check Magisk access and Chrome, then check status.",
                    "Нет подтверждения. Проверьте доступ Magisk, Chrome и статус службы."));
        }
    }
}
