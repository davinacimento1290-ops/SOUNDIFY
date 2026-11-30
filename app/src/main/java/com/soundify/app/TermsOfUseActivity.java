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
        "O SOUNDIFY é um aplicativo de reprodução e organização de mídia, com recursos como biblioteca local, playlists, controles de reprodução, letras e ferramentas auxiliares. Os recursos podem mudar entre versões.\n\n" +

        "2. ACEITAÇÃO E IDADE\n" +
        "Ao marcar a caixa e selecionar “ACEITAR E CONTINUAR”, você confirma que leu e concorda com estes termos. Se você não tiver idade legal para aceitar contratos em seu local, peça a um responsável legal que leia e autorize o uso. Não use o aplicativo se não concordar.\n\n" +

        "3. ARQUIVOS E DIREITOS AUTORAIS\n" +
        "Você é responsável pelos arquivos de áudio, vídeo, letras e demais conteúdos que importar, reproduzir, editar ou enviar. Use somente conteúdos que possua ou tenha autorização para utilizar. O SOUNDIFY não concede licença sobre músicas ou gravações de terceiros e não autoriza distribuição ou compartilhamento ilegal.\n\n" +

        "4. ARMAZENAMENTO E PRIVACIDADE\n" +
        "O aplicativo pode acessar arquivos e mídias que você selecionar ou autorizar, para disponibilizá-los na biblioteca e nos recursos escolhidos. A disponibilidade, local de armazenamento e persistência dos dados podem variar conforme o recurso, a versão do Android e as configurações do aparelho. Antes de desinstalar o aplicativo, faça cópias de segurança dos arquivos ou dados importantes. Não considere o aplicativo como único meio de backup.\n\n" +

        "5. RECURSOS DE INTELIGÊNCIA ARTIFICIAL E SERVIÇOS EXTERNOS\n" +
        "Alguns recursos de IA ou processamento online podem depender de serviços de terceiros. Quando um recurso exigir envio de áudio, letra ou outro arquivo para um provedor externo, o envio deverá ser apresentado de forma clara e depender de uma ação específica de confirmação sua. Ao confirmar, o conteúdo selecionado poderá ser processado pelo provedor conforme os termos e a política de privacidade dele. Verifique essas condições antes de enviar. Não insira dados pessoais, confidenciais ou de terceiros sem autorização. Recursos identificados como pendentes ou indisponíveis não devem ser considerados ativos.\n\n" +

        "6. INTERNET, CUSTOS E TERCEIROS\n" +
        "Recursos online podem exigir conexão, conta, chave de acesso ou pagamento a terceiros. Eventuais cobranças, limites, disponibilidade e regras são definidos pelo respectivo provedor, não pelo SOUNDIFY. Não compartilhe senhas ou chaves secretas no aplicativo de forma insegura.\n\n" +

        "7. USO ADEQUADO\n" +
        "Não utilize o aplicativo para violar direitos autorais, privacidade, segurança, leis ou direitos de outras pessoas. Você deve respeitar as regras do Android, dos serviços conectados e da legislação aplicável.\n\n" +

        "8. DISPONIBILIDADE E LIMITAÇÕES\n" +
        "O aplicativo é fornecido conforme disponibilizado em cada versão. Podem ocorrer falhas, incompatibilidades, interrupções ou perda de dados. Mantenha backups e atualize o aplicativo por fontes confiáveis. Na máxima extensão permitida pela lei, não há garantia de funcionamento ininterrupto ou compatibilidade com todos os arquivos e dispositivos. Nada nestes termos elimina direitos obrigatórios garantidos pela legislação ao consumidor.\n\n" +

        "9. ALTERAÇÕES DOS TERMOS\n" +
        "Estes termos podem ser atualizados quando recursos ou requisitos mudarem. Se uma nova versão exigir nova aceitação, o aplicativo exibirá novamente esta tela antes de liberar o acesso. A versão aceita fica registrada localmente no aparelho.\n\n" +

        "10. CONTATO E INFORMAÇÕES\n" +
        "Consulte a página oficial do projeto ou o canal de suporte disponibilizado pelo responsável pelo SOUNDIFY para dúvidas, solicitações ou informações adicionais. Não envie senhas, tokens ou dados sensíveis em solicitações de suporte.";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        required = getIntent().getBooleanExtra(EXTRA_REQUIRED, true);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(16));
        root.setBackgroundColor(0xFF070D19);

        TextView brand = new TextView(this);
        brand.setText("SOUNDIFY");
        brand.setTextColor(0xFF38BDF8);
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
        intro.setTextColor(0xFFB8C7DA);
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
        body.setBackgroundColor(0xFF101B2B);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (required) {
            acceptance = new CheckBox(this);
            acceptance.setText("Li e aceito os Termos de Uso.");
            acceptance.setTextColor(0xFFFFFFFF);
            acceptance.setTextSize(14);
            acceptance.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF38BDF8));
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
