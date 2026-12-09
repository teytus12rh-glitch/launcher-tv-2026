package br.com.correatv.launcher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Corrêa TV - launcher leve para Android TV antigo (5.x).
 * Só usa o framework do Android: sem bibliotecas, sem anúncios, sem rastreadores.
 */
public class MainActivity extends Activity {

    // ========================= CONFIGURAÇÕES (edite aqui) =========================
    private static final boolean MOSTRAR_CLIMA = true;
    private static final String CIDADE = "Jacarezinho";
    private static final String LATITUDE = "-23.16";
    private static final String LONGITUDE = "-49.97";
    private static final boolean SOM_AO_NAVEGAR = true;
    private static final int MAX_FAVORITOS = 5;
    private static final int XBOX_HDMI = 1;                         // Xbox ligado no HDMI 1
    private static final long PROTETOR_APOS_MS = 15L * 60L * 1000L; // 15 minutos
    // ==============================================================================

    private static final int COR_PADRAO = 0xFF3A6EA5;
    private static final int COR_BASE = 0xFF0A0E1C;
    private static final String PREF_FAVORITOS = "favoritos";
    private static final String PREF_OCULTOS = "ocultos";

    // Tamanho das miniaturas guardadas na memória (a TV tem pouca RAM)
    private static final int BANNER_W = 320;
    private static final int BANNER_H = 180;
    private static final int ICONE_TAM = 128;

    private static final long CLIMA_INTERVALO_MS = 30L * 60L * 1000L;
    private static final long CLIMA_RETRY_MS = 5L * 60L * 1000L;

    private GridView grid;
    private LinearLayout linhaFavoritos;
    private LinearLayout linhaEntradas;
    private View raiz;
    private View protetor;
    private View protetorCaixa;
    private TextView txtHora;
    private TextView txtData;
    private TextView txtClima;
    private TextView protetorHora;
    private TextView protetorData;
    private AppAdapter adapter;
    private AudioManager audio;
    private SharedPreferences prefs;
    private AlertDialog dialogo;

    private final List<AppItem> todos = new ArrayList<AppItem>();
    private final List<AppItem> favoritos = new ArrayList<AppItem>();
    private final List<AppItem> grade = new ArrayList<AppItem>();
    private final Handler handler = new Handler();
    private final Locale ptBR = new Locale("pt", "BR");
    private final SimpleDateFormat fmtHora = new SimpleDateFormat("HH:mm", ptBR);
    private final SimpleDateFormat fmtData =
            new SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", ptBR);

    private GradientDrawable fundo;
    private ValueAnimator animFundo;
    private int corExibida = COR_PADRAO;

    private long ultimoClimaMs = 0;
    private int ultimaPosicao = -1;
    private int geracaoCarga = 0;
    private View selecionada;
    private boolean primeiraCarga = true;
    private boolean protetorAtivo = false;
    private String ultimaHora = "";
    private String assinaturaApps = "";

    // ----------------------------------------------------------------------
    // Ciclo de vida
    // ----------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("correatv", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        raiz = findViewById(R.id.root);
        grid = (GridView) findViewById(R.id.grid);
        linhaFavoritos = (LinearLayout) findViewById(R.id.favoritos);
        linhaEntradas = (LinearLayout) findViewById(R.id.entradas);
        txtHora = (TextView) findViewById(R.id.clock);
        txtData = (TextView) findViewById(R.id.date);
        txtClima = (TextView) findViewById(R.id.weather);
        protetor = findViewById(R.id.protetor);
        protetorCaixa = findViewById(R.id.protetorCaixa);
        protetorHora = (TextView) findViewById(R.id.protetorHora);
        protetorData = (TextView) findViewById(R.id.protetorData);
        if (!MOSTRAR_CLIMA) {
            txtClima.setVisibility(View.GONE);
        }

        // Fundo em degradê que muda conforme o app selecionado
        fundo = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{misturar(COR_PADRAO, COR_BASE, 0.5f), COR_BASE});
        raiz.setBackground(fundo);

        adapter = new AppAdapter();
        grid.setAdapter(adapter);

        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < grade.size()) {
                    abrirApp(grade.get(position));
                }
            }
        });

        // Segurar o OK: menu (favoritos, ocultar, detalhes, desinstalar)
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < grade.size()) {
                    mostrarMenu(grade.get(position));
                }
                return true;
            }
        });

        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (selecionada != null && selecionada != view) {
                    destacar(selecionada, false);
                }
                if (view != null) {
                    destacar(view, true);
                    selecionada = view;
                }
                if (position >= 0 && position < grade.size()) {
                    mudarFundo(grade.get(position).cor);
                }
                if (ultimaPosicao != -1 && position != ultimaPosicao) {
                    tocarSom();
                }
                ultimaPosicao = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // Ao sair da grade (subindo para os favoritos), tira o destaque do item
        grid.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean temFoco) {
                View sel = grid.getSelectedView();
                if (sel != null) {
                    sel.setSelected(temFoco);
                    destacar(sel, temFoco);
                }
            }
        });

        // Instalou/removeu app: atualiza a lista (fica registrado enquanto o launcher existir)
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pacotesReceiver, f);

        montarEntradas();
        carregarApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(tick);
        handler.post(tick);
        reiniciarOcioso();

        if (MOSTRAR_CLIMA) {
            long agora = System.currentTimeMillis();
            handler.removeCallbacks(climaTask);
            if (agora - ultimoClimaMs > 20L * 60L * 1000L) {
                handler.post(climaTask);
            } else {
                handler.postDelayed(climaTask, CLIMA_INTERVALO_MS);
            }
        }
        if (getCurrentFocus() == null && !primeiraCarga) {
            focarInicio();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(climaTask);
        handler.removeCallbacks(ociosoTask);
        esconderProtetor();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        geracaoCarga++; // descarta carregamentos em andamento
        handler.removeCallbacksAndMessages(null);
        if (animFundo != null) {
            animFundo.cancel();
        }
        fecharDialogo();
        try {
            unregisterReceiver(pacotesReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Apertou HOME estando no launcher: volta ao início
        esconderProtetor();
        fecharDialogo();
        grid.smoothScrollToPosition(0);
        focarInicio();
    }

    @Override
    public void onBackPressed() {
        // Launcher não fecha com o botão voltar
    }

    // ----------------------------------------------------------------------
    // Protetor de tela (relógio grande após ficar parado)
    // ----------------------------------------------------------------------

    private final Runnable ociosoTask = new Runnable() {
        @Override
        public void run() {
            mostrarProtetor();
        }
    };

    private void reiniciarOcioso() {
        handler.removeCallbacks(ociosoTask);
        handler.postDelayed(ociosoTask, PROTETOR_APOS_MS);
    }

    private void mostrarProtetor() {
        fecharDialogo();
        protetorAtivo = true;
        protetor.setVisibility(View.VISIBLE);
        deslocarProtetor();
    }

    private void esconderProtetor() {
        protetorAtivo = false;
        protetor.setVisibility(View.GONE);
    }

    private void deslocarProtetor() {
        // Muda um pouco de posição a cada minuto (evita marcas na tela)
        protetorCaixa.setTranslationX((float) ((Math.random() - 0.5) * dp(300)));
        protetorCaixa.setTranslationY((float) ((Math.random() - 0.5) * dp(160)));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int tecla = event.getKeyCode();
        // O volume sempre funciona, mesmo com o protetor de tela ligado
        if (tecla == KeyEvent.KEYCODE_VOLUME_UP || tecla == KeyEvent.KEYCODE_VOLUME_DOWN
                || tecla == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return super.dispatchKeyEvent(event);
        }
        reiniciarOcioso();
        if (protetorAtivo) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                esconderProtetor();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        reiniciarOcioso();
        if (protetorAtivo) {
            if (ev.getAction() == MotionEvent.ACTION_UP) {
                esconderProtetor();
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    // ----------------------------------------------------------------------
    // Relógio e data
    // ----------------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date agora = new Date();
            String hora = fmtHora.format(agora);
            String data = fmtData.format(agora);
            if (data.length() > 0) {
                data = Character.toUpperCase(data.charAt(0)) + data.substring(1);
            }
            txtHora.setText(hora);
            txtData.setText(data);
            protetorHora.setText(hora);
            protetorData.setText(data);
            if (protetorAtivo && !hora.equals(ultimaHora)) {
                deslocarProtetor();
            }
            ultimaHora = hora;
            handler.postDelayed(this, 15000);
        }
    };

    // ----------------------------------------------------------------------
    // Clima (Open-Meteo: gratuito, sem chave, sem anúncios)
    // ----------------------------------------------------------------------

    private final Runnable climaTask = new Runnable() {
        @Override
        public void run() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String texto = null;
                    try {
                        texto = baixarClima();
                    } catch (Exception ignored) {
                    }
                    final String resultado = texto;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) {
                                return;
                            }
                            handler.removeCallbacks(climaTask);
                            if (resultado != null) {
                                txtClima.setText(resultado);
                                ultimoClimaMs = System.currentTimeMillis();
                                handler.postDelayed(climaTask, CLIMA_INTERVALO_MS);
                            } else {
                                handler.postDelayed(climaTask, CLIMA_RETRY_MS);
                            }
                        }
                    });
                }
            }).start();
        }
    };

    private String baixarClima() {
        String caminho = "api.open-meteo.com/v1/forecast?latitude=" + LATITUDE
                + "&longitude=" + LONGITUDE
                + "&current=temperature_2m,weather_code&timezone=auto";
        String[] esquemas = {"https://", "http://"};
        for (String esquema : esquemas) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(esquema + caminho).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                if (c.getResponseCode() != 200) {
                    continue;
                }
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String linha;
                while ((linha = r.readLine()) != null) {
                    sb.append(linha);
                }
                r.close();
                JSONObject atual = new JSONObject(sb.toString()).getJSONObject("current");
                long temp = Math.round(atual.getDouble("temperature_2m"));
                int codigo = atual.getInt("weather_code");
                return CIDADE + " · " + temp + "°C · " + descricaoClima(codigo);
            } catch (Exception e) {
                // tenta o próximo esquema
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }
        return null;
    }

    private static String descricaoClima(int c) {
        if (c == 0) return "Céu limpo";
        if (c == 1 || c == 2) return "Parcialmente nublado";
        if (c == 3) return "Nublado";
        if (c == 45 || c == 48) return "Neblina";
        if (c >= 51 && c <= 57) return "Garoa";
        if (c >= 61 && c <= 67) return "Chuva";
        if (c >= 71 && c <= 77) return "Neve";
        if (c >= 80 && c <= 82) return "Pancadas de chuva";
        if (c == 85 || c == 86) return "Neve";
        if (c >= 95) return "Tempestade";
        return "";
    }

    // ----------------------------------------------------------------------
    // Atalhos de entrada (HDMI / Xbox) e Configurações
    // ----------------------------------------------------------------------

    private static class Entrada {
        String rotulo;
        String id;
    }

    private List<Entrada> descobrirEntradas() {
        List<Entrada> lista = new ArrayList<Entrada>();
        try {
            TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            if (tim != null) {
                for (TvInputInfo info : tim.getTvInputList()) {
                    if (info.getType() == TvInputInfo.TYPE_HDMI && info.isPassthroughInput()) {
                        CharSequence nome = info.loadLabel(this); // API 21+
                        Entrada e = new Entrada();
                        e.rotulo = nome != null ? nome.toString() : "HDMI";
                        e.id = info.getId();
                        lista.add(e);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(lista, new Comparator<Entrada>() {
            @Override
            public int compare(Entrada a, Entrada b) {
                return a.rotulo.compareToIgnoreCase(b.rotulo);
            }
        });
        return lista;
    }

    private static int numeroDe(String s) {
        String d = s.replaceAll("\\D", "");
        if (d.length() == 0 || d.length() > 3) {
            return -1;
        }
        try {
            return Integer.parseInt(d);
        } catch (Exception e) {
            return -1;
        }
    }

    private void montarEntradas() {
        linhaEntradas.removeAllViews();
        List<Entrada> lista = descobrirEntradas();
        if (lista.isEmpty()) {
            // A TV não informou as entradas: mostra HDMI 1 a 3 (podem não funcionar)
            for (int n = 1; n <= 3; n++) {
                Entrada e = new Entrada();
                e.rotulo = "HDMI " + n;
                e.id = null;
                lista.add(e);
            }
        }
        for (final Entrada e : lista) {
            String rotulo = e.rotulo;
            if (numeroDe(rotulo) == XBOX_HDMI) {
                rotulo = "Xbox Series S · " + rotulo;
            }
            linhaEntradas.addView(criarPilula(rotulo, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    abrirEntrada(e);
                }
            }));
        }
        // A tela de Configurações da TV não aparece na lista de apps: atalho próprio
        linhaEntradas.addView(criarPilula("Configurações", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                abrirConfiguracoes();
            }
        }));
    }

    private void abrirEntrada(Entrada e) {
        if (e.id == null) {
            toast("Esta TV não informou as entradas HDMI");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(e.id));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast("Não foi possível trocar de entrada nesta TV");
        }
    }

    private void abrirConfiguracoes() {
        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Não foi possível abrir as configurações");
        }
    }

    private TextView criarPilula(String texto, View.OnClickListener clique) {
        TextView t = new TextView(this);
        t.setText(texto);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setPadding(dp(18), dp(8), dp(18), dp(8));
        t.setBackgroundResource(R.drawable.pill_bg);
        t.setFocusable(true);
        t.setOnClickListener(clique);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(12);
        t.setLayoutParams(lp);
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean temFoco) {
                destacar(v, temFoco);
                if (temFoco) {
                    tocarSom();
                    mudarFundo(COR_PADRAO);
                }
            }
        });
        return t;
    }

    // ----------------------------------------------------------------------
    // Lista de apps, favoritos e ocultos
    // ----------------------------------------------------------------------

    private static class AppItem {
        String label;
        String pacote;
        String categoria;
        ComponentName componente;
        Bitmap imagem;
        boolean banner;
        int cor = COR_PADRAO;
    }

    private final BroadcastReceiver pacotesReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Várias mensagens seguidas (instalação/atualização): agrupa em uma só
            handler.removeCallbacks(recarregarTask);
            handler.postDelayed(recarregarTask, 800);
        }
    };

    private final Runnable recarregarTask = new Runnable() {
        @Override
        public void run() {
            carregarApps();
        }
    };

    private void carregarApps() {
        final int minha = ++geracaoCarga;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppItem> novos = lerApps();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (minha != geracaoCarga || isFinishing()) {
                            return; // chegou uma carga mais nova
                        }
                        StringBuilder sb = new StringBuilder();
                        for (AppItem a : novos) {
                            sb.append(a.pacote).append('\n');
                        }
                        String assinatura = sb.toString();
                        boolean igual = assinatura.equals(assinaturaApps);
                        assinaturaApps = assinatura;
                        if (!igual) {
                            todos.clear();
                            todos.addAll(novos);
                            aplicarListas();
                        }
                        if (primeiraCarga) {
                            primeiraCarga = false;
                            focarInicio();
                        }
                    }
                });
            }
        }).start();
    }

    private List<AppItem> lerApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, AppItem> mapa = new LinkedHashMap<String, AppItem>();
        String[] categorias = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};

        for (String cat : categorias) {
            Intent filtro = new Intent(Intent.ACTION_MAIN);
            filtro.addCategory(cat);
            List<ResolveInfo> lista = pm.queryIntentActivities(filtro, 0);
            for (ResolveInfo ri : lista) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || mapa.containsKey(pkg)) {
                    continue;
                }
                AppItem item = new AppItem();
                item.pacote = pkg;
                item.categoria = cat;
                item.componente = new ComponentName(pkg, ri.activityInfo.name);
                CharSequence nome = ri.loadLabel(pm);
                item.label = nome != null ? nome.toString() : pkg;
                try {
                    Drawable banner = null;
                    try {
                        banner = ri.activityInfo.loadBanner(pm);
                    } catch (Exception ignored) {
                    }
                    if (banner != null) {
                        item.imagem = renderizar(banner, BANNER_W, BANNER_H, true);
                        item.banner = true;
                    } else {
                        item.imagem = renderizar(ri.loadIcon(pm), ICONE_TAM, ICONE_TAM, false);
                        item.banner = false;
                    }
                    item.cor = corDoBitmap(item.imagem);
                } catch (Throwable t) {
                    // sem memória ou imagem inválida: o app aparece só com o nome
                    item.imagem = null;
                }
                mapa.put(pkg, item);
            }
        }

        List<AppItem> resultado = new ArrayList<AppItem>(mapa.values());
        final Collator col = Collator.getInstance(ptBR);
        col.setStrength(Collator.PRIMARY); // ignora acento e maiúscula
        Collections.sort(resultado, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return col.compare(a.label, b.label);
            }
        });
        return resultado;
    }

    /**
     * Desenha o ícone/banner em uma imagem pequena. Isso evita guardar na memória
     * banners enormes de alguns apps (a TV tem pouca RAM).
     */
    private static Bitmap renderizar(Drawable d, int w, int h, boolean preencher) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        int iw = d.getIntrinsicWidth();
        int ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) {
            iw = w;
            ih = h;
        }
        float s = preencher
                ? Math.max((float) w / iw, (float) h / ih)
                : Math.min((float) w / iw, (float) h / ih);
        int dw = Math.round(iw * s);
        int dh = Math.round(ih * s);
        int l = (w - dw) / 2;
        int t = (h - dh) / 2;
        d.setBounds(l, t, l + dw, t + dh);
        d.draw(c);
        return bmp;
    }

    /** Cor predominante (e viva) da imagem, usada para tingir o fundo. */
    private static int corDoBitmap(Bitmap src) {
        Bitmap p = null;
        try {
            p = Bitmap.createScaledBitmap(src, 16, 16, true);
            float r = 0, g = 0, b = 0, peso = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int px = p.getPixel(x, y);
                    if (Color.alpha(px) < 128) {
                        continue;
                    }
                    Color.colorToHSV(px, hsv);
                    float w = hsv[1] * hsv[2];
                    r += Color.red(px) * w;
                    g += Color.green(px) * w;
                    b += Color.blue(px) * w;
                    peso += w;
                }
            }
            if (peso < 2f) {
                return COR_PADRAO;
            }
            return Color.rgb((int) (r / peso), (int) (g / peso), (int) (b / peso));
        } catch (Throwable t) {
            return COR_PADRAO;
        } finally {
            if (p != null && p != src) {
                p.recycle();
            }
        }
    }

    private List<String> lerLista(String chave) {
        List<String> l = new ArrayList<String>();
        String s = prefs.getString(chave, "");
        if (s.length() > 0) {
            Collections.addAll(l, s.split("\n"));
        }
        return l;
    }

    private void salvarLista(String chave, List<String> l) {
        prefs.edit().putString(chave, TextUtils.join("\n", l)).apply();
    }

    private void aplicarListas() {
        List<String> favs = lerLista(PREF_FAVORITOS);
        List<String> ocultos = lerLista(PREF_OCULTOS);
        favoritos.clear();
        grade.clear();
        for (String p : favs) {
            if (ocultos.contains(p)) {
                continue;
            }
            for (AppItem a : todos) {
                if (a.pacote.equals(p)) {
                    favoritos.add(a);
                    break;
                }
            }
        }
        for (AppItem a : todos) {
            if (!ocultos.contains(a.pacote) && !favoritos.contains(a)) {
                grade.add(a);
            }
        }
        montarFavoritos();
        selecionada = null;
        ultimaPosicao = -1;
        adapter.notifyDataSetChanged();
        grid.post(new Runnable() {
            @Override
            public void run() {
                if (getCurrentFocus() == null) {
                    focarInicio();
                }
            }
        });
    }

    private void focarInicio() {
        if (!favoritos.isEmpty() && linhaFavoritos.getChildCount() > 0) {
            linhaFavoritos.getChildAt(0).requestFocus();
        } else {
            grid.requestFocus();
            grid.setSelection(0);
        }
    }

    private int larguraFavorito() {
        int disponivel = getResources().getDisplayMetrics().widthPixels - dp(72);
        return Math.min(dp(200), disponivel / MAX_FAVORITOS);
    }

    private void montarFavoritos() {
        linhaFavoritos.removeAllViews();
        if (favoritos.isEmpty()) {
            TextView dica = new TextView(this);
            dica.setText("Segure o OK em um app abaixo para fixá-lo aqui (até " + MAX_FAVORITOS + " favoritos)");
            dica.setTextColor(0xFFB0BEC5);
            dica.setTextSize(16);
            dica.setPadding(dp(8), dp(36), 0, dp(36));
            linhaFavoritos.addView(dica);
            return;
        }
        for (AppItem a : favoritos) {
            linhaFavoritos.addView(criarCartao(a));
        }
    }

    private View criarCartao(final AppItem item) {
        View v = getLayoutInflater().inflate(R.layout.item_app, linhaFavoritos, false);
        preencher(v, item);
        int larg = larguraFavorito();
        v.setLayoutParams(new LinearLayout.LayoutParams(larg, ViewGroup.LayoutParams.WRAP_CONTENT));
        v.findViewById(R.id.card).getLayoutParams().height = (larg - dp(8)) * 9 / 16;
        v.setFocusable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                abrirApp(item);
            }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View x) {
                mostrarMenu(item);
                return true;
            }
        });
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View x, boolean temFoco) {
                x.setSelected(temFoco);
                destacar(x, temFoco);
                if (temFoco) {
                    tocarSom();
                    mudarFundo(item.cor);
                }
            }
        });
        return v;
    }

    private void preencher(View v, AppItem item) {
        View card = v.findViewById(R.id.card);
        ImageView icone = (ImageView) v.findViewById(R.id.icon);
        TextView nome = (TextView) v.findViewById(R.id.label);
        icone.setImageBitmap(item.imagem);
        icone.setScaleType(item.banner ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        int pad = dp(item.banner ? 3 : 24);
        card.setPadding(pad, pad, pad, pad);
        nome.setText(item.label);
    }

    // ----------------------------------------------------------------------
    // Ações
    // ----------------------------------------------------------------------

    private void abrirApp(AppItem item) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(item.categoria);
            i.setComponent(item.componente);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Exception e) {
            toast("Não foi possível abrir " + item.label);
        }
    }

    private void abrirDetalhes(AppItem item) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + item.pacote));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast("Indisponível nesta TV");
        } catch (Exception e) {
            toast("Indisponível nesta TV");
        }
    }

    private void desinstalar(AppItem item) {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.pacote));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Não foi possível desinstalar nesta TV");
        }
    }

    private void mostrarMenu(final AppItem item) {
        boolean ehFavorito = lerLista(PREF_FAVORITOS).contains(item.pacote);
        String[] opcoes = {
                ehFavorito ? "Remover dos favoritos" : "Fixar nos favoritos",
                "Ocultar este app",
                "Detalhes do app",
                "Desinstalar",
                "Mostrar apps ocultos"
        };
        fecharDialogo();
        dialogo = new AlertDialog.Builder(this)
                .setTitle(item.label)
                .setItems(opcoes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            alternarFavorito(item);
                        } else if (which == 1) {
                            ocultar(item);
                        } else if (which == 2) {
                            abrirDetalhes(item);
                        } else if (which == 3) {
                            desinstalar(item);
                        } else {
                            mostrarOcultos();
                        }
                    }
                })
                .show();
    }

    private void fecharDialogo() {
        if (dialogo != null && dialogo.isShowing()) {
            try {
                dialogo.dismiss();
            } catch (Exception ignored) {
            }
        }
        dialogo = null;
    }

    private void alternarFavorito(AppItem item) {
        List<String> favs = lerLista(PREF_FAVORITOS);
        if (favs.contains(item.pacote)) {
            favs.remove(item.pacote);
        } else {
            if (favs.size() >= MAX_FAVORITOS) {
                toast("Máximo de " + MAX_FAVORITOS + " favoritos. Remova um antes.");
                return;
            }
            favs.add(item.pacote);
        }
        salvarLista(PREF_FAVORITOS, favs);
        aplicarListas();
    }

    private void ocultar(AppItem item) {
        List<String> ocultos = lerLista(PREF_OCULTOS);
        if (!ocultos.contains(item.pacote)) {
            ocultos.add(item.pacote);
        }
        List<String> favs = lerLista(PREF_FAVORITOS);
        favs.remove(item.pacote);
        salvarLista(PREF_OCULTOS, ocultos);
        salvarLista(PREF_FAVORITOS, favs);
        aplicarListas();
    }

    private void mostrarOcultos() {
        final List<String> ocultos = lerLista(PREF_OCULTOS);
        final List<AppItem> itens = new ArrayList<AppItem>();
        for (AppItem a : todos) {
            if (ocultos.contains(a.pacote)) {
                itens.add(a);
            }
        }
        if (itens.isEmpty()) {
            toast("Nenhum app oculto");
            return;
        }
        String[] nomes = new String[itens.size()];
        for (int i = 0; i < nomes.length; i++) {
            nomes[i] = itens.get(i).label;
        }
        fecharDialogo();
        dialogo = new AlertDialog.Builder(this)
                .setTitle("Apps ocultos (escolha um para mostrar)")
                .setItems(nomes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        ocultos.remove(itens.get(which).pacote);
                        salvarLista(PREF_OCULTOS, ocultos);
                        aplicarListas();
                    }
                })
                .show();
    }

    // ----------------------------------------------------------------------
    // Visual
    // ----------------------------------------------------------------------

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void tocarSom() {
        if (SOM_AO_NAVEGAR && audio != null) {
            audio.playSoundEffect(AudioManager.FX_FOCUS_NAVIGATION_DOWN);
        }
    }

    private void destacar(View v, boolean ligado) {
        v.animate()
                .scaleX(ligado ? 1.1f : 1f)
                .scaleY(ligado ? 1.1f : 1f)
                .translationZ(ligado ? 10f : 0f)
                .setDuration(120)
                .start();
    }

    private static int misturar(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    private void aplicarFundo(int cor) {
        fundo.setColors(new int[]{misturar(cor, COR_BASE, 0.5f), COR_BASE});
    }

    private void mudarFundo(int alvo) {
        if (animFundo != null) {
            animFundo.cancel();
        }
        animFundo = ValueAnimator.ofObject(new ArgbEvaluator(), corExibida, alvo);
        animFundo.setDuration(600);
        animFundo.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                corExibida = (Integer) a.getAnimatedValue();
                aplicarFundo(corExibida);
            }
        });
        animFundo.start();
    }

    private class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return grade.size();
        }

        @Override
        public Object getItem(int position) {
            return grade.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.item_app, parent, false);
            }
            preencher(v, grade.get(position));

            boolean ligado = position == grid.getSelectedItemPosition() && grid.hasFocus();
            v.animate().cancel();
            v.setScaleX(ligado ? 1.1f : 1f);
            v.setScaleY(ligado ? 1.1f : 1f);
            v.setTranslationZ(ligado ? 10f : 0f);
            return v;
        }
    }
}
