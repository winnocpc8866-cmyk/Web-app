package top.sadafnet.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.net.TrafficStats;

public class MainActivity extends Activity {
    private static final String PREFS = "arzone_vpn_secure";
    private static final String DATA = "profiles_encrypted";
    private static final String KEY_ALIAS = "AR_ZONE_PPTP_PROFILE_KEY";
    private static final int BG = Color.rgb(9, 14, 28);
    private static final int PANEL = Color.rgb(19, 28, 48);
    private static final int TEXT = Color.rgb(239, 244, 255);
    private static final int MUTED = Color.rgb(151, 165, 190);
    private static final int BLUE = Color.rgb(55, 124, 255);
    private final ArrayList<Profile> profiles = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Spinner profileSpinner;
    private TextView selectedServer, connectionStatus, ipValue, uploadValue, downloadValue;
    private CheckBox autoReconnect;
    private long lastTx = -1, lastRx = -1;
    private int selected = 0;

    private static class Profile {
        String name, host, port, username, password;
        Profile(String n, String h, String p, String u, String pass) {
            name=n; host=h; port=p; username=u; password=pass;
        }
        JSONObject toJson() throws Exception {
            JSONObject o=new JSONObject();
            o.put("name",name); o.put("host",host); o.put("port",port);
            o.put("username",username); o.put("password",password);
            return o;
        }
        static Profile fromJson(JSONObject o) {
            return new Profile(o.optString("name"),o.optString("host"),
                    o.optString("port","1723"),o.optString("username"),o.optString("password"));
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        loadProfiles();
        buildScreen();
        refreshProfileUi();
        updateTraffic();
        handler.postDelayed(monitor, 1000);
        checkPublicIp();
    }

    private void buildScreen() {
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20),dp(18),dp(20),dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);
        setContentView(scroll);

        TextView brand=label("AR ZONE",27,Color.WHITE,true);
        root.addView(brand);
        TextView subtitle=label("PPTP VPN CLIENT  •  MIKROTIK",11,MUTED,true);
        subtitle.setLetterSpacing(.12f);
        root.addView(subtitle,lp(-1,dp(24),0,0,0,dp(18)));

        LinearLayout status=card();
        root.addView(status,lp(-1,-2,0,0,0,dp(16)));
        row(status);
        TextView statusTitle=label("Connection status",14,MUTED,true);
        status.addView(statusTitle,new LinearLayout.LayoutParams(0,-2,1));
        connectionStatus=label("Not connected",13,Color.rgb(255,190,80),true);
        status.addView(connectionStatus);
        TextView hint=label("No VPN tunnel is active",12,MUTED,false);
        status.addView(hint,lp(-1,-2,0,dp(12),0,0));

        TextView profileTitle=section("SERVER PROFILE");
        root.addView(profileTitle);
        LinearLayout profileCard=card();
        root.addView(profileCard,lp(-1,-2,0,dp(8),0,dp(16)));
        profileSpinner=new Spinner(this);
        profileSpinner.setBackground(tint(Color.rgb(29,42,68),12));
        profileCard.addView(profileSpinner,lp(-1,dp(50),0,0,0,dp(10)));
        selectedServer=label("No server selected",12,MUTED,false);
        profileCard.addView(selectedServer,lp(-1,-2,0,0,0,dp(12)));
        LinearLayout actions=row(profileCard);
        Button add=button("＋ Add");
        Button edit=button("Edit");
        Button delete=button("Delete");
        actions.addView(add,new LinearLayout.LayoutParams(0,dp(44),1));
        actions.addView(edit,new LinearLayout.LayoutParams(0,dp(44),1));
        actions.addView(delete,new LinearLayout.LayoutParams(0,dp(44),1));
        add.setOnClickListener(v->showProfileDialog(-1));
        edit.setOnClickListener(v->{if(!profiles.isEmpty())showProfileDialog(selected);});
        delete.setOnClickListener(v->deleteProfile());

        Button connect=button("Connect to PPTP Server");
        connect.setTextSize(15);
        connect.setBackground(tint(BLUE,14));
        root.addView(connect,lp(-1,dp(54),0,0,0,dp(12)));
        connect.setOnClickListener(v->showPptpLimitation());

        autoReconnect=new CheckBox(this);
        autoReconnect.setText("Auto reconnect (preference only)");
        autoReconnect.setTextColor(TEXT);
        autoReconnect.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE));
        root.addView(autoReconnect,lp(-1,dp(42),0,0,0,dp(18)));
        autoReconnect.setOnCheckedChangeListener((b,checked)->
                getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("auto_reconnect",checked).apply());
        autoReconnect.setChecked(getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("auto_reconnect",false));

        root.addView(section("NETWORK MONITOR"));
        LinearLayout stats=row(null);
        root.addView(stats,lp(-1,-2,0,dp(8),0,dp(12)));
        LinearLayout down=statCard("DOWNLOAD");
        LinearLayout up=statCard("UPLOAD");
        stats.addView(down,new LinearLayout.LayoutParams(0,dp(100),1));
        stats.addView(up,new LinearLayout.LayoutParams(0,dp(100),1));
        downloadValue=(TextView)down.getChildAt(1);
        uploadValue=(TextView)up.getChildAt(1);

        LinearLayout ip=card();
        root.addView(ip,lp(-1,-2,0,0,0,dp(16)));
        row(ip);
        TextView ipTitle=label("Public IP address",13,MUTED,true);
        ip.addView(ipTitle,new LinearLayout.LayoutParams(0,-2,1));
        Button refresh=button("Refresh");
        refresh.setTextSize(11);
        ip.addView(refresh,lp(dp(88),dp(36),0,0,0,0));
        ipValue=label("Checking…",19,TEXT,true);
        ip.addView(ipValue,lp(-1,-2,0,dp(12),0,0));
        refresh.setOnClickListener(v->checkPublicIp());

        TextView foot=label("AR ZONE • PPTP profile manager",11,MUTED,false);
        foot.setGravity(Gravity.CENTER);
        root.addView(foot,lp(-1,dp(38),0,dp(8),0,0));
    }

    private LinearLayout card() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16),dp(15),dp(16),dp(15));
        l.setBackground(tint(PANEL,16));
        return l;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        if(parent!=null) parent.addView(l,lp(-1,-2,0,0,0,0));
        return l;
    }
    private LinearLayout statCard(String title) {
        LinearLayout l=card();
        TextView t=label(title,10,MUTED,true);
        l.addView(t);
        TextView value=label("0 B/s",19,TEXT,true);
        l.addView(value,lp(-1,-2,0,dp(12),0,0));
        return l;
    }
    private TextView section(String s) {
        TextView t=label(s,11,MUTED,true);
        t.setLetterSpacing(.1f);
        return t;
    }
    private TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    private Button button(String s) {
        Button b=new Button(this);
        b.setText(s); b.setTextColor(Color.WHITE); b.setTextSize(12);
        b.setAllCaps(false); b.setBackground(tint(Color.rgb(37,54,83),11));
        return b;
    }
    private GradientDrawable tint(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private LinearLayout.LayoutParams lp(int w,int h,int l,int t,int r,int b) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);
        p.setMargins(l==0?0:dp(l),t==0?0:dp(t),r==0?0:dp(r),b==0?0:dp(b));
        return p;
    }
    private int dp(int n) { return (int)(n*getResources().getDisplayMetrics().density+.5f); }

    private void refreshProfileUi() {
        ArrayList<String> names=new ArrayList<>();
        for(Profile p:profiles) names.add(p.name+"  •  "+p.host);
        if(names.isEmpty()) names.add("No profiles — add a server");
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        profileSpinner.setAdapter(a);
        profileSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> p) {}
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id) {
                if(!profiles.isEmpty() && pos<profiles.size()) selected=pos;
                updateSelectedText();
            }
        });
        updateSelectedText();
    }
    private void updateSelectedText() {
        if(profiles.isEmpty()) { selectedServer.setText("Add your MikroTik PPTP server details."); return; }
        Profile p=profiles.get(Math.min(selected,profiles.size()-1));
        selectedServer.setText("Server: "+p.host+":"+p.port+"    •    User: "+p.username);
    }

    private void showProfileDialog(int index) {
        boolean editing=index>=0 && index<profiles.size();
        Profile old=editing?profiles.get(index):new Profile("My MikroTik","", "1723","","");
        LinearLayout form=new LinearLayout(this);
        form.setPadding(dp(20),dp(8),dp(20),0);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText name=field("Enter a profile name",old.name);
        EditText host=field("Example: 203.0.113.10 or vpn.example.com",old.host);
        EditText port=field("Default: 1723",old.port);
        EditText user=field("Enter your MikroTik PPP username",old.username);
        EditText pass=field("Enter your PPTP password",old.password);
        port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        pass.setInputType(129);
        addLabeledField(form,"PROFILE NAME",name);
        addLabeledField(form,"SERVER IP / HOSTNAME  (REQUIRED)",host);
        addLabeledField(form,"PPTP PORT",port);
        addLabeledField(form,"PPTP USERNAME  (REQUIRED)",user);
        addLabeledField(form,"PPTP PASSWORD",pass);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(editing?"Edit server profile":"Add server profile")
                .setView(form).setNegativeButton("Cancel",null)
                .setPositiveButton("Save",null).create();
        dialog.setOnShowListener(x->dialog.getButton(-1).setOnClickListener(v->{
            String h=host.getText().toString().trim();
            String u=user.getText().toString().trim();
            String portText=port.getText().toString().trim();
            if(h.isEmpty()) {
                host.setError("Server IP or hostname is required");
                host.requestFocus();
                return;
            }
            if(u.isEmpty()) {
                user.setError("PPTP username is required");
                user.requestFocus();
                return;
            }
            String portValue=portText.isEmpty()?"1723":portText;
            int portNumber;
            try { portNumber=Integer.parseInt(portValue); }
            catch(NumberFormatException ex) {
                port.setError("Enter a valid port number");
                port.requestFocus();
                return;
            }
            if(portNumber<1 || portNumber>65535) {
                port.setError("Port must be between 1 and 65535");
                port.requestFocus();
                return;
            }
            ArrayList<Profile> previous=new ArrayList<>(profiles);
            int previousSelected=selected;
            Profile p=new Profile(name.getText().toString().trim().isEmpty()?"MikroTik":name.getText().toString().trim(),
                    h,String.valueOf(portNumber),u,pass.getText().toString());
            if(editing) profiles.set(index,p); else profiles.add(p);
            selected=editing?index:profiles.size()-1;
            if(saveProfiles()) {
                refreshProfileUi();
                Toast.makeText(this,"Server profile saved",Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            } else {
                profiles.clear();
                profiles.addAll(previous);
                selected=previousSelected;
            }
        }));
        dialog.show();
    }
    private void addLabeledField(LinearLayout form,String title,EditText input) {
        TextView caption=label(title,10,Color.rgb(76,91,116),true);
        caption.setLetterSpacing(.04f);
        form.addView(caption,lp(-1,dp(18),0,dp(7),0,0));
        form.addView(input,lp(-1,dp(42),0,0,0,dp(3)));
    }
    private EditText field(String hint,String value) {
        EditText e=new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(Color.rgb(25,35,52));
        e.setHintTextColor(Color.rgb(135,146,164));
        e.setTextSize(14);
        e.setPadding(dp(8),dp(4),dp(8),dp(4));
        e.setSelectAllOnFocus(false);
        return e;
    }
    private void deleteProfile() {
        if(profiles.isEmpty()) return;
        new AlertDialog.Builder(this).setTitle("Delete profile?")
                .setMessage("Remove "+profiles.get(selected).name+" from this device?")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                    profiles.remove(selected);selected=Math.max(0,selected-1);
                    if(saveProfiles()) refreshProfileUi();
                }).show();
    }
    private void showPptpLimitation() {
        new AlertDialog.Builder(this).setTitle("PPTP connection unavailable")
                .setMessage("এই build-এ PPTP tunnel engine যুক্ত নেই। PPTP-এর TCP 1723-এর পাশাপাশি GRE (IP protocol 47) transport প্রয়োজন। সাধারণ non-root Android app থেকে raw GRE transport নির্ভরযোগ্যভাবে চালানো যায় না। তাই কোনো VPN connection শুরু হয়নি এবং Connected দেখানো হবে না।")
                .setPositiveButton("OK",null).show();
    }

    private void loadProfiles() {
        try {
            String encrypted=getSharedPreferences(PREFS,MODE_PRIVATE).getString(DATA,null);
            if(encrypted==null)return;
            byte[] all=Base64.decode(encrypted,Base64.NO_WRAP);
            byte[] iv=new byte[12];System.arraycopy(all,0,iv,0,12);
            byte[] cipherText=new byte[all.length-12];System.arraycopy(all,12,cipherText,0,cipherText.length);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,getSecretKey(),new GCMParameterSpec(128,iv));
            JSONArray arr=new JSONArray(new String(c.doFinal(cipherText),StandardCharsets.UTF_8));
            for(int i=0;i<arr.length();i++)profiles.add(Profile.fromJson(arr.getJSONObject(i)));
            getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("auto_reconnect",
                    getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("auto_reconnect",false)).apply();
        } catch(Exception e) { Toast.makeText(this,"Could not decrypt saved profiles. Add them again.",Toast.LENGTH_LONG).show(); }
    }
    private boolean saveProfiles() {
        try {
            JSONArray arr=new JSONArray();
            for(Profile p:profiles)arr.put(p.toJson());
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,getSecretKey());
            byte[] iv=c.getIV(), encrypted=c.doFinal(arr.toString().getBytes(StandardCharsets.UTF_8));
            byte[] combined=new byte[iv.length+encrypted.length];
            System.arraycopy(iv,0,combined,0,iv.length);
            System.arraycopy(encrypted,0,combined,iv.length,encrypted.length);
            getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString(DATA,Base64.encodeToString(combined,Base64.NO_WRAP)).apply();
            return true;
        } catch(Exception e) {
            Toast.makeText(this,"Secure storage error: "+e.getMessage(),Toast.LENGTH_LONG).show(); return false;
        }
    }
    private SecretKey getSecretKey() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY_ALIAS))return (SecretKey)ks.getKey(KEY_ALIAS,null);
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return kg.generateKey();
    }

    private void checkPublicIp() {
        ipValue.setText("Checking…");
        executor.execute(()->{
            String result="Unavailable";HttpURLConnection conn=null;
            try {
                conn=(HttpURLConnection)new URL("https://api.ipify.org").openConnection();
                conn.setConnectTimeout(8000);conn.setReadTimeout(8000);
                BufferedReader r=new BufferedReader(new InputStreamReader(conn.getInputStream()));
                result=r.readLine();r.close();
            } catch(Exception ignored) { }
            finally { if(conn!=null)conn.disconnect(); }
            final String ip=result;
            runOnUiThread(()->{if(ipValue!=null)ipValue.setText(ip);});
        });
    }
    private final Runnable monitor=new Runnable() {
        @Override public void run() { updateTraffic();handler.postDelayed(this,1000); }
    };
    private void updateTraffic() {
        long tx=TrafficStats.getTotalTxBytes(),rx=TrafficStats.getTotalRxBytes();
        if(tx>=0&&rx>=0&&lastTx>=0&&lastRx>=0) {
            uploadValue.setText(rate((tx-lastTx)));
            downloadValue.setText(rate((rx-lastRx)));
        }
        lastTx=tx;lastRx=rx;
    }
    private String rate(long bytes) {
        double v=Math.max(0,bytes);
        if(v>=1024*1024)return String.format(Locale.US,"%.1f MB/s",v/1024/1024);
        if(v>=1024)return String.format(Locale.US,"%.0f KB/s",v/1024);
        return String.format(Locale.US,"%.0f B/s",v);
    }
    @Override protected void onDestroy() {
        handler.removeCallbacks(monitor);executor.shutdownNow();super.onDestroy();
    }
}
