package com.soundify.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Local, in-app terms screen. No browser or external website is required.
 */
public final class TermsOfUseActivity extends Activity {
    public static final int TERMS_VERSION = 1;
    public static final String PREFS = "soundify_legal";
    public static final String KEY_ACCEPTED_VERSION = "accepted_terms_version";
    public static final String EXTRA_REQUIRED = "terms_required";

    private boolean required;
    private CheckBox acceptance;
    private Button continueButton;

    private static final String TERMS_TEXT =
        "1. SOBRE O SOUNDIFY\n" +
        "O SOUNDIFY é um aplicativo de reprodução e organização de mídia, com biblioteca local, coleções, favoritos, fila de reprodução, letras sincronizadas e ferramentas do player. Os recursos disponíveis dependem da versão instalada.\n\n" +

        "2. CONTA E ACESSO\n" +
        "A conta Soundify utiliza nome de usuário e senha. O acesso DONO possui autenticação administrativa separada. Somente o proprietário autorizado pode publicar, renomear ou excluir arquivos da biblioteca compartilhada.\n\n" +

        "3. ARQUIVOS E DIREITOS AUTORAIS\n" +
        "Você é responsável pelos arquivos de áudio, vídeo e letras que importar, reproduzir ou enviar. Use somente conteúdos que possua ou tenha autorização para utilizar. O SOUNDIFY não concede licença sobre músicas ou gravações de terceiros.\n\n" +

        "4. ARMAZENAMENTO E PRIVACIDADE\n" +
        "O aplicativo acessa os arquivos que você selecionar ou autorizar. A biblioteca local fica no aparelho; os arquivos publicados no DONO ficam no serviço remoto configurado pelo projeto. Faça cópias de segurança dos conteúdos importantes.\n\n" +

        "5. INTERNET E SERVIÇOS EXTERNOS\n" +
        "A conta e a biblioteca compartilhada exigem conexão com a internet. A disponibilidade depende do serviço de hospedagem e do armazenamento persistente configurado. Não compartilhe suas senhas ou sessões de acesso.\n\n" +

        "6. USO ADEQUADO\n" +
        "Não utilize o aplicativo para violar direitos autorais, privacidade, segurança, leis ou direitos de outras pessoas. Respeite as regras do Android e a legislação aplicável.\n\n" +

        "7. DISPONIBILIDADE E LIMITAÇÕES\n" +
        "Podem ocorrer falhas, incompatibilidades ou interrupções. Mantenha backups e atualize o aplicativo por fontes confiáveis. Nenhuma versão deve ser considerada garantia de funcionamento ininterrupto em todos os dispositivos.\n\n" +

        "8. ALTERAÇÕES E CONTATO\n" +
        "Estes termos podem ser atualizados quando o aplicativo mudar. Consulte a página oficial do projeto ou o canal de suporte disponibilizado pelo responsável pelo SOUNDIFY para dúvidas. Não envie senhas ou dados sensíveis em solicitações de suporte.";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        required = getIntent().getBooleanExtra(EXTRA_REQUIRED, true);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(16));
        root.setBackgroundColor(0xFF08090B);

        TextView brand = new TextView(this);
        brand.setText("SOUNDIFY");
        brand.setTextColor(0xFFD6B15C);
        brand.setTextSize(13);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(brand, new LinearLayout.LayoutParams(-1, dp(24)));

        TextView title = new TextView(this);
        title.setText("TERMOS DE USO");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(25);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(42)));

        TextView intro = new TextView(this);
        intro.setText("Leia as condições de utilização do aplicativo. Esta página é exibida dentro do SOUNDIFY e não abre um site.");
        intro.setTextColor(0xFFAAA39A);
        intro.setTextSize(13);
        intro.setPadding(0, 0, 0, dp(12));
        root.addView(intro);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        TextView body = new TextView(this);
        body.setText(TERMS_TEXT);
        body.setTextColor(0xFFE2E8F0);
        body.setTextSize(14);
        body.setLineSpacing(dp(3), 1.0f);
        body.setPadding(dp(14), dp(14), dp(14), dp(18));
        body.setBackgroundColor(0xFF151719);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (required) {
            acceptance = new CheckBox(this);
            acceptance.setText("Li e aceito os Termos de Uso.");
            acceptance.setTextColor(0xFFFFFFFF);
            acceptance.setTextSize(14);
            acceptance.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFFD6B15C));
            LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(-1, dp(52));
            checkParams.topMargin = dp(8);
            root.addView(acceptance, checkParams);
        }

        continueButton = new Button(this);
        continueButton.setText(required ? "ACEITAR E CONTINUAR" : "VOLTAR AO APP");
        continueButton.setEnabled(!required);
        root.addView(continueButton, new LinearLayout.LayoutParams(-1, dp(52)));

        if (required) {
            acceptance.setOnCheckedChangeListener((button, checked) ->
                continueButton.setEnabled(checked));
        }
        continueButton.setOnClickListener(v -> {
            if (required) {
                if (acceptance == null || !acceptance.isChecked()) return;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putInt(KEY_ACCEPTED_VERSION, TERMS_VERSION)
                    .apply();
                setResult(Activity.RESULT_OK);
            } else {
                setResult(Activity.RESULT_CANCELED);
            }
            finish();
        });

        setContentView(root);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
