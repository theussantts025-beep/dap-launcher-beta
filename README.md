<p align="center">
  <img src="assets/identidade/dap-launcher-icon-original.jpg" alt="Ícone do LaunchDAP" width="180" />
</p>

# LaunchDAP Beta 0.0.2
O LaunchDAP é uma tela inicial Android feita para deixar a música no centro da experiência. O projeto mira especialmente celulares mais antigos e combina player em tela cheia, biblioteca local e acesso aos aplicativos instalados.
## Benefícios e recursos
- **Tela de música:** capa em destaque, título, artista, progresso, volume e controles.
- **Visual adaptativo:** gradiente baseado nas cores da capa; barras de status e navegação acompanham o tema.
- **Biblioteca local:** reprodução offline de faixas do aparelho, importação de áudio e filtro de MP3.
- **Controles:** fila, avançar, voltar, pausar, repetição, aleatório e controle pela notificação.
- **Players externos:** pode mostrar faixa e controles quando o Android e o outro app disponibilizam uma sessão de mídia.
- **Letras:** pode ler letras fornecidas pelo player, incorporadas ao MP3 ou importadas em formato LRC. Há opções de romanização e tradução.
- **Celulares modestos:** capas e ícones carregam em segundo plano e o cache é limitado para reduzir o uso de memória. O desempenho depende do aparelho.
## Instalar no celular
1. Baixe o [APK beta 0.0.2](https://github.com/theussantts025-beep/dap-launcher-beta/raw/refs/heads/main/LaunchDAP-Beta-0.0.2.apk) no celular.
2. Abra o arquivo. Se solicitado, permita ao navegador ou gerenciador de arquivos instalar apps.
3. Confirme e abra **LaunchDAP**.
4. Para usá-lo como launcher, escolha **Usar DAP como tela inicial** no aviso do Android ou defina-o pelo menu/Ajustes.
5. Para voltar ao launcher anterior, use **Configurações do Android → Apps → Apps padrão → App de início** (o nome varia por fabricante).
Este APK é uma versão beta de depuração para avaliação, não uma versão da Play Store.
## Como usar
- **Músicas locais:** permita o acesso à mídia e use **Importar áudio** para escolher arquivos offline.
- **Outros players:** toque em **Ativar players** e conceda o acesso às notificações. O DAP recebe somente os dados expostos pelo Android e pelo player.
- **Velocidade:** funciona no player local. Em players externos, depende do suporte do app e do Android 10 ou superior.
- **Ritmo:** o pulso rítmico modula o volume do player local. O Android não permite que o launcher processe livremente o áudio dos outros apps.
- **Apps instalados:** em Ajustes do DAP, abra **Aplicativos instalados**.
- **Letras:** use a letra sincronizada oferecida pelo player, a letra incorporada ao MP3 ou importe um arquivo `.lrc`. Tradução requer internet.
## Bugs conhecidos e limitações
- **YouTube:** login Google e biblioteca privada (curtidas e histórico) ainda não estão integrados. Links públicos podem abrir no player incorporado; o DAP não baixa músicas do YouTube para uso offline.
- **Busca de letras:** não há busca automática confiável pela internet. Sem letra fornecida pelo player ou incorporada ao MP3, importe um `.lrc`. A tradução externa pode falhar por conexão ou indisponibilidade do serviço.
- **Letras de streaming:** a sincronização depende de o player publicar texto com marcação de tempo; muitos apps só divulgam título e artista.
- **Velocidade externa:** alguns players ignoram o comando. O pulso de ritmo está disponível no player local.
- **Gesto Início/Recentes:** o Android e a interface do fabricante controlam a navegação. Defina o DAP como launcher padrão; o comportamento varia entre aparelhos.
- **Desempenho:** há otimizações para pouca memória, mas não é possível garantir a mesma fluidez em todo aparelho com 1 GB de RAM. Formatos de áudio também dependem do dispositivo.
## Compilar o código-fonte
Requisitos: JDK 17 ou superior, Android SDK Platform 36 e Build Tools 36.0.0. Abra a pasta no Android Studio e sincronize o Gradle, ou execute no Windows: `build-beta.ps1`.
O script gera `app/build/outputs/apk/debug/LaunchDAP-Beta-0.0.2.apk` e usa uma chave de depuração local. Para atualizar uma instalação existente, mantenha a mesma chave de assinatura.
Código-fonte: [LaunchDAP-Beta-0.0.2-Source.zip](https://github.com/theussantts025-beep/dap-launcher-beta/blob/main/LaunchDAP-Beta-0.0.2-Source.zip).

## Comandos opcionais para remover apps via ADB

> **Atenção:** estes comandos removem apps apenas do usuário Android 0; não apagam a partição do sistema. Os nomes mudam por fabricante e versão. Um pacote ausente pode retornar erro, sem afetar os outros. Não remova componentes de Configurações, interface do sistema, instalador de pacotes, telefonia essencial ou o launcher de recuperação. Faça backup e mantenha outra forma de restaurar o launcher.
>
> No Windows, instale as Platform Tools oficiais, ative a depuração USB, conecte o celular e confirme `adb devices` antes de continuar. Confira nomes instalados com `adb shell pm list packages`. Execute os comandos no PowerShell.

### Versão 1: modo DAP sem Google Play

Remove relógio e calculadora comuns, apps Google de uso diário, Play Store e os serviços Google Play/Framework. Isso desativa recursos que dependem desses serviços, incluindo instalação e atualização pela Play Store, login Google e algumas notificações.

```powershell
$packages = @(
  'com.android.deskclock',
  'com.sec.android.app.clockpackage',
  'com.android.calculator2',
  'com.sec.android.app.popupcalculator',
  'com.google.android.googlequicksearchbox',
  'com.google.android.youtube',
  'com.google.android.apps.youtube.music',
  'com.google.android.gm',
  'com.google.android.apps.maps',
  'com.google.android.apps.photos',
  'com.google.android.apps.docs',
  'com.google.android.apps.sheets',
  'com.google.android.apps.slides',
  'com.google.android.calendar',
  'com.google.android.keep',
  'com.google.android.apps.tachyon',
  'com.google.android.apps.meetings',
  'com.google.android.apps.nbu.files',
  'com.android.chrome',
  'com.android.vending',
  'com.google.android.gms',
  'com.google.android.gsf',
  'com.google.android.gsf.login'
)
foreach ($package in $packages) { adb shell pm uninstall --user 0 $package }
```

### Versão 2: manter telefone, contatos, mensagens e Play Store

Remove os mesmos tipos de relógio, calculadora e apps Google de uso diário, mas preserva telefone, contatos, mensagens, Play Store e os serviços Google necessários para ela funcionar.

```powershell
$packages = @(
  'com.android.deskclock',
  'com.sec.android.app.clockpackage',
  'com.android.calculator2',
  'com.sec.android.app.popupcalculator',
  'com.google.android.googlequicksearchbox',
  'com.google.android.youtube',
  'com.google.android.apps.youtube.music',
  'com.google.android.gm',
  'com.google.android.apps.maps',
  'com.google.android.apps.photos',
  'com.google.android.apps.docs',
  'com.google.android.apps.sheets',
  'com.google.android.apps.slides',
  'com.google.android.calendar',
  'com.google.android.keep',
  'com.google.android.apps.tachyon',
  'com.google.android.apps.meetings',
  'com.google.android.apps.nbu.files',
  'com.android.chrome'
)
foreach ($package in $packages) { adb shell pm uninstall --user 0 $package }
```

Para restaurar um pacote removido do usuário 0, use `adb shell cmd package install-existing --user 0 NOME_DO_PACOTE`. Por exemplo: `adb shell cmd package install-existing --user 0 com.android.vending`. Alguns fabricantes não permitem remover certos pacotes; confira a saída do ADB e o nome exato no aparelho antes de personalizar as listas.

## Artes de divulgação

As artes usam uma captura real da versão beta no Moto E6 Play; os textos e a composição são vetoriais.

- [Formato feed (1200 × 1500)](assets/promocao/montagem-dap-player.svg)
- [Formato story (1080 × 1920)](assets/promocao/montagem-dap-story.svg)

## Ícone do aplicativo

O ícone do LaunchDAP usa a arte escolhida pelo autor do projeto. O APK inclui versões adaptativas e tamanhos para as telas Android; a imagem original está em [assets/identidade/dap-launcher-icon-original.jpg](assets/identidade/dap-launcher-icon-original.jpg).
