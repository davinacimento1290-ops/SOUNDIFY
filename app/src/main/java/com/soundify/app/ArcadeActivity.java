package com.soundify.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ArcadeActivity extends Activity {
    private static final int BG = Color.rgb(7, 7, 11);
    private static final int PANEL = Color.rgb(19, 19, 27);
    private static final int MUTED = Color.rgb(153, 157, 173);
    private final List<Game> games = new ArrayList<>();
    private LinearLayout catalog;
    private EditText search;
    private String activeFilter = "TODOS";

    private static final class Game {
        final String title, genre, dimension, description, badge;
        final int colorA, colorB;
        Game(String title, String genre, String dimension, String badge,
             String description, int colorA, int colorB) {
            this.title = title; this.genre = genre; this.dimension = dimension;
            this.badge = badge; this.description = description;
            this.colorA = colorA; this.colorB = colorB;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        seedGames();
        buildScreen();
    }

    private void seedGames() {
        games.add(new Game("KOMBAT ARENA", "LUTA • COMBOS", "3D", "FIGHT",
                "Jogo de luta 3D com personagens originais, arenas, combos e progressão.", 0xFF541B35, 0xFF17101F));
        games.add(new Game("PATCH BOMBA", "LABIRINTO • ESTRATÉGIA", "2D", "ARCADE",
                "Aventura 2D em labirintos, com fases, obstáculos, itens e desafios.", 0xFFB85B19, 0xFF29151B));
        games.add(new Game("ANDREAS CITY", "MUNDO ABERTO • CARROS", "3D", "OPEN WORLD",
                "Projeto de mundo aberto 3D com cidade explorável, veículos e missões originais.", 0xFF176B70, 0xFF101C2C));
        games.add(new Game("STREET RACE", "CORRIDA • GARAGEM", "3D", "RACING",
                "Corridas 3D com veículos dirigíveis, física, pistas e melhorias.", 0xFF2455A5, 0xFF11182B));
        games.add(new Game("SHADOW NINJA", "PLATAFORMA • AVENTURA", "2D", "ADVENTURE",
                "Aventura 2D desenhada, com fases, chefes e habilidades desbloqueáveis.", 0xFF573E9C, 0xFF171326));
        games.add(new Game("LAST SURVIVOR", "SOBREVIVÊNCIA • AÇÃO", "3D", "SURVIVAL",
                "Sobrevivência 3D com exploração, coleta de recursos e inimigos fictícios.", 0xFF49652D, 0xFF151D18));
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(20), dp(12), dp(20), dp(12));
        TextView back = text("‹", 34, Color.WHITE, true);
        back.setGravity(Gravity.CENTER);
        top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> finish());
        TextView brand = text("SOUNDIFY", 14, 0xFFB7B7C7, true);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(0, -2, 1);
        brandParams.leftMargin = dp(8);
        top.addView(brand, brandParams);
        TextView tag = text("ARCADE  /  01", 11, 0xFFB18CFF, true);
        top.addView(tag);
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(28));

        TextView eyebrow = text("SUA PRÓXIMA PARTIDA COMEÇA AQUI", 10, 0xFFB18CFF, true);
        content.addView(eyebrow);
        TextView title = text("ARCADE", 38, Color.WHITE, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(3);
        content.addView(title, titleParams);
        TextView subtitle = text("Um universo de jogos. Cada um com seu próprio estilo.", 13, MUTED, false);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(2);
        content.addView(subtitle, subParams);

        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(rounded(0xFF101827, 24));
        hero.setClipToOutline(true);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, dp(220));
        heroParams.topMargin = dp(22);
        content.addView(hero, heroParams);
        hero.addView(new ArcadeCitySceneView(this), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout heroOverlay = new LinearLayout(this);
        heroOverlay.setOrientation(LinearLayout.VERTICAL);
        heroOverlay.setGravity(Gravity.BOTTOM);
        heroOverlay.setPadding(dp(18), dp(14), dp(18), dp(16));
        heroOverlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xD9000714}));
        TextView heroTag = text("SOUNDIFY ORIGINAL • OPEN WORLD", 10, 0xFF72E5FF, true);
        heroOverlay.addView(heroTag);
        TextView heroTitle = text("ANDREAS CITY", 29, Color.WHITE, true);
        LinearLayout.LayoutParams ht = new LinearLayout.LayoutParams(-1, -2);
        ht.topMargin = dp(4);
        heroOverlay.addView(heroTitle, ht);
        TextView heroDesc = text("Uma cidade viva. Estradas, luzes e liberdade para explorar.", 12, 0xFFE0E6F2, false);
        LinearLayout.LayoutParams hd = new LinearLayout.LayoutParams(-1, -2);
        hd.topMargin = dp(2);
        heroOverlay.addView(heroDesc, hd);
        TextView heroAction = text("EXPLORAR PROJETO  ↗", 10, 0xFF8CEBFF, true);
        LinearLayout.LayoutParams ha = new LinearLayout.LayoutParams(-1, -2);
        ha.topMargin = dp(8);
        heroOverlay.addView(heroAction, ha);
        hero.addView(heroOverlay, new FrameLayout.LayoutParams(-1, -1));
        hero.setOnClickListener(v -> showDetails(games.get(2)));

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xFF777B8B);
        search.setHint("  Buscar jogo...");
        search.setTextSize(14);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackground(rounded(PANEL, 14));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(50));
        searchParams.topMargin = dp(20);
        content.addView(search, searchParams);

        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setPadding(0, dp(14), 0, dp(8));
        for (String filter : new String[]{"TODOS", "3D", "2D", "LUTA", "CORRIDA", "AVENTURA"}) {
            TextView chip = text(filter, 11, Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(15), 0, dp(15), 0);
            chip.setBackground(rounded(filter.equals(activeFilter) ? 0xFF7446C8 : PANEL, 18));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(36));
            cp.rightMargin = dp(8);
            filters.addView(chip, cp);
            chip.setOnClickListener(v -> {
                activeFilter = filter;
                for (int i = 0; i < filters.getChildCount(); i++) {
                    TextView item = (TextView) filters.getChildAt(i);
                    item.setBackground(rounded(item.getText().toString().equals(activeFilter) ? 0xFF7446C8 : PANEL, 18));
                }
                renderCatalog();
            });
        }
        filterScroll.addView(filters);
        content.addView(filterScroll);

        LinearLayout section = new LinearLayout(this);
        section.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionTitle = text("TODOS OS JOGOS", 15, Color.WHITE, true);
        section.addView(sectionTitle, new LinearLayout.LayoutParams(0, dp(36), 1));
        TextView count = text("CATÁLOGO", 10, MUTED, true);
        section.addView(count);
        content.addView(section);

        catalog = new LinearLayout(this);
        catalog.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams catalogParams = new LinearLayout.LayoutParams(-1, -2);
        catalogParams.topMargin = dp(8);
        content.addView(catalog, catalogParams);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderCatalog(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        TextView footer = text("MAIS JOGOS SERÃO ADICIONADOS • SOUNDIFY ARCADE", 9, 0xFF666A78, true);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, dp(44));
        fp.topMargin = dp(16);
        content.addView(footer, fp);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        renderCatalog();
    }

    private void renderCatalog() {
        if (catalog == null) return;
        catalog.removeAllViews();
        String query = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<Game> visible = new ArrayList<>();
        for (Game game : games) {
            boolean matchesQuery = game.title.toLowerCase(Locale.ROOT).contains(query)
                    || game.genre.toLowerCase(Locale.ROOT).contains(query);
            boolean matchesFilter = "TODOS".equals(activeFilter)
                    || game.dimension.equals(activeFilter)
                    || game.genre.toUpperCase(Locale.ROOT).contains(activeFilter);
            if (matchesQuery && matchesFilter) visible.add(game);
        }
        if (visible.isEmpty()) {
            TextView empty = text("Nenhum jogo encontrado. Tente outra busca.", 13, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            catalog.addView(empty, new LinearLayout.LayoutParams(-1, dp(90)));
            return;
        }
        for (int i = 0; i < visible.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Game first = visible.get(i);
            row.addView(gameCard(first), new LinearLayout.LayoutParams(0, dp(218), 1));
            if (i + 1 < visible.size()) {
                View gap = new View(this);
                row.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
                row.addView(gameCard(visible.get(i + 1)), new LinearLayout.LayoutParams(0, dp(218), 1));
            } else {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(218));
            rp.bottomMargin = dp(12);
            catalog.addView(row, rp);
        }
    }

    private View gameCard(Game game) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(9), dp(9), dp(9), dp(10));
        card.setBackground(rounded(PANEL, 17));
        TextView cover = text(game.title, 17, Color.WHITE, true);
        cover.setGravity(Gravity.BOTTOM | Gravity.LEFT);
        cover.setPadding(dp(12), dp(12), dp(10), dp(12));
        cover.setBackground(gradient(game.colorA, game.colorB, 14));
        cover.setMaxLines(2);
        card.addView(cover, new LinearLayout.LayoutParams(-1, dp(126)));
        LinearLayout meta = new LinearLayout(this);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView dimension = text(game.dimension, 10, 0xFFC7A9FF, true);
        meta.addView(dimension, new LinearLayout.LayoutParams(0, dp(28), 1));
        TextView badge = text(game.badge, 8, MUTED, true);
        meta.addView(badge);
        card.addView(meta);
        TextView genre = text(game.genre, 9, 0xFFB7BAC8, true);
        card.addView(genre);
        TextView details = text("VER DETALHES  →", 9, Color.WHITE, true);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, dp(25));
        dp.topMargin = dp(5);
        card.addView(details, dp);
        card.setOnClickListener(v -> showDetails(game));
        return card;
    }

    private void showDetails(Game game) {
        new AlertDialog.Builder(this)
                .setTitle(game.title)
                .setMessage(game.dimension + "  •  " + game.genre + "\n\n" + game.description
                        + "\n\nStatus: interface do catálogo criada. O desenvolvimento do gameplay será uma etapa separada.")
                .setPositiveButton("ENTENDI", (dialog, which) -> dialog.dismiss())
                .show();
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{start, end});
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
