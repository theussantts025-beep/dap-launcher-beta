# LaunchDAP Beta 0.0.2

O LaunchDAP é uma tela inicial Android feita para deixar a música no centro da experiência. O projeto mira especialmente celulares mais antigos e inclui uma interface de reprodução em tela cheia, biblioteca local e acesso aos aplicativos instalados.

## O que você ganha

- **Tela inicial de música:** capa em destaque, título e artista, controles, volume e progresso.
- **Visual que acompanha o álbum:** gradiente baseado nas cores dominantes da capa e barras do sistema adaptadas ao tema.
- **Estilo da tela inicial:** escolha as cores do álbum ou o tema de cor do Android; o relógio e a data podem ficar à esquerda, no centro, à direita ou ocultos.
- **Modo deitado e em pé:** o player reorganiza capa e controles conforme a orientação, com títulos centralizados e espaçamento adaptável.
- **Música local e offline:** navegue pelas faixas do aparelho, importe arquivos de áudio e filtre a biblioteca para MP3.
- **Controle de reprodução:** fila, avançar, voltar, pausar, repetição, aleatório e controles na notificação.
- **Outros players:** quando o Android e o app de música expõem uma sessão de mídia, o DAP pode mostrar a faixa atual e enviar comandos de reprodução.
- **Letras:** busca automática na LRCLIB, além de letras fornecidas pelo player, incorporadas ao MP3 ou importadas como arquivo LRC. A beta também oferece romanização e tradução opcional para português e outros idiomas.
- **Gaveta de apps:** usa uma superfície sólida baseada no tema Android; segure um aplicativo para abrir, ver informações, desinstalar, ocultar ou editar nome e ícone.
- **Aparelhos modestos:** capas e ícones são carregados em segundo plano e o cache é limitado para reduzir o uso de memória. O resultado ainda depende do modelo do celular e da versão do Android.

## Instalar no celular

1. Baixe o [APK beta](https://github.com/theussantts025-beep/dap-launcher-beta/raw/refs/heads/main/LaunchDAP-Beta-0.0.2.apk) no celular.
2. Abra o arquivo baixado. Se o Android pedir, permita temporariamente que o navegador ou o gerenciador de arquivos instale apps.
3. Confirme a instalação e abra **LaunchDAP**.
4. Para usar o DAP como tela inicial, escolha **Usar DAP como tela inicial** quando o Android perguntar. Também é possível defini-lo pelo menu ou em Ajustes.
5. Para voltar à tela inicial anterior, altere o app de tela inicial padrão em **Configurações do Android → Apps → Apps padrão → App de início**. O nome pode variar conforme o fabricante.

Esta é uma versão beta de depuração, feita para avaliação. O aviso do Android sobre instalar um APK baixado fora da loja é esperado.

## Primeiros passos

- **Biblioteca local:** permita o acesso à música quando solicitado. Use **Importar áudio** para escolher arquivos para a biblioteca offline.
- **Players externos:** toque em **Ativar players** e conceda o acesso às notificações quando o Android solicitar. O DAP só recebe os dados de mídia que o outro player e o Android disponibilizam.
- **Velocidade:** no player local, ajuste a velocidade pelas opções. Para outros players, o comando depende do suporte do app de música; a API pública de controle de velocidade de sessões de mídia requer Android 10 ou superior.
- **Ritmo:** o pulso rítmico modula o volume da reprodução local. O Android não permite ao launcher processar livremente o áudio de qualquer outro app.
- **Aplicativos instalados:** abra a gaveta pelo botão de estrela ou use **Ajustes → Aplicativos instalados**. Segure um app para ver as ações; a lista de ocultos fica no menu de três pontos.
- **Letras:** a beta tenta buscar a faixa na LRCLIB. Se o player ou serviço não tiver letra sincronizada, a versão em texto simples avança em intervalos estimados. Também é possível importar um `.lrc`; a tradução precisa de conexão com a internet.

## Bugs conhecidos e limitações da beta

- **YouTube:** a biblioteca privada, músicas curtidas e login da conta Google ainda não estão integrados. Links públicos podem abrir no player incorporado, mas o DAP não baixa músicas do YouTube para uso offline.
- **Busca e sincronização de letras:** a busca depende da faixa existir na LRCLIB e de haver conexão. Letras em texto simples usam tempos estimados; apenas letras com marcações de tempo oferecem sincronização precisa. A tradução pede o idioma original e o destino, usa um serviço externo com limite diário e pode falhar por conexão ou indisponibilidade.
- **Letras de players externos:** sincronização depende de o player publicar texto com marcação de tempo; muitos apps publicam somente título e artista.
- **Velocidade em players externos:** funciona somente quando o Android e o app de música aceitam o comando. Alguns players ignoram esse controle. O pulso de ritmo fica disponível no player local.
- **Gestos e botão Início:** o Android ou a interface do fabricante controla os gestos e a tela de recentes. Defina o DAP como tela inicial padrão; o comportamento pode variar entre aparelhos.
- **Desempenho:** a beta aplica medidas para pouca memória, mas não garante a mesma fluidez em todo aparelho com 1 GB de RAM. Formatos de áudio e capas também dependem dos recursos do dispositivo.

## Compilar o código-fonte

Requisitos: JDK 17 ou superior, Android SDK Platform 36 e Build Tools 36.0.0. Abra a pasta no Android Studio e sincronize o Gradle, ou execute no Windows:

```powershell
.\build-beta.ps1
```

O script gera `app/build/outputs/apk/debug/LaunchDAP-Beta-0.0.2.apk` e usa uma chave de depuração local. O APK publicado neste repositório é uma build beta; para atualizar uma instalação existente, mantenha a mesma chave de assinatura usada na compilação.

O código-fonte compactado está em [LaunchDAP-Beta-0.0.2-Source.zip](https://github.com/theussantts025-beep/dap-launcher-beta/blob/main/LaunchDAP-Beta-0.0.2-Source.zip).

## Remover apps pré-instalados com ADB (opcional)

Os dois exemplos abaixo são para Windows PowerShell e removem os pacotes somente do usuário principal do Android (`--user 0`). Eles não apagam o APK da partição de fábrica e normalmente podem ser revertidos. É preciso instalar o Android Platform-Tools, ativar **Opções do desenvolvedor → Depuração USB**, conectar o aparelho e autorizar este computador. Confira primeiro os pacotes do aparelho com `adb shell pm list packages`.

Os nomes variam entre versões do Android, operadoras e modelos. As listas incluem nomes comuns do Galaxy S10e e apps Google visíveis ao usuário. Um pacote ausente só retorna erro; remova da lista os nomes que não existirem. Não use remoção automática de todo pacote de sistema: mantenha componentes como System UI, Configurações, instalador de pacotes, serviços de telefonia e launcher de recuperação.

### Versão 1: perfil DAP mínimo

Remove relógio, calculadora, apps Samsung opcionais listados, apps Google comuns, telefone/contatos/mensagens e também Play Store e serviços Google. Sem telefone, contatos e mensagens, essas funções deixam de ficar disponíveis pelos apps usuais. Remover Play Services e Google Services Framework desativa login e recursos que dependem deles.

```powershell
$dapRemoverPacotes = @(
  "com.sec.android.app.clockpackage", "com.android.deskclock",
  "com.sec.android.app.popupcalculator", "com.android.calculator2",
  "com.samsung.android.app.spage", "com.samsung.android.app.tips",
  "com.samsung.android.bixby.agent", "com.samsung.android.bixby.wakeup",
  "com.samsung.android.game.gamehome", "com.samsung.android.game.gametools",
  "com.samsung.android.arzone", "com.sec.android.app.samsungapps",
  "com.samsung.android.dialer", "com.samsung.android.contacts",
  "com.samsung.android.messaging", "com.android.dialer",
  "com.android.contacts", "com.android.messaging", "com.android.mms",
  "com.google.android.dialer", "com.google.android.contacts",
  "com.google.android.apps.messaging", "com.google.android.googlequicksearchbox",
  "com.google.android.youtube", "com.google.android.apps.youtube.music",
  "com.google.android.apps.maps", "com.google.android.gm",
  "com.google.android.apps.photos", "com.google.android.apps.docs",
  "com.google.android.apps.nbu.files", "com.google.android.apps.tachyon",
  "com.google.android.apps.books", "com.google.android.videos",
  "com.google.android.music", "com.google.android.apps.magazines",
  "com.google.android.calendar", "com.google.android.apps.walletnfcrel",
  "com.google.android.apps.translate", "com.google.android.keep",
  "com.google.android.play.games", "com.google.android.apps.wellbeing",
  "com.google.android.apps.chromecast.app", "com.google.android.apps.podcasts",
  "com.google.android.apps.subscriptions.red",
  "com.android.vending", "com.google.android.gms",
  "com.google.android.gsf", "com.google.android.gsf.login"
)
foreach ($dapPacote in $dapRemoverPacotes) {
  adb shell pm uninstall --user 0 $dapPacote
}
```

### Versão 2: manter telefone, contatos, mensagens e Play Store

Remove relógio, calculadora, apps Samsung opcionais listados e os apps Google comuns. Mantém os apps de telefone, contatos e mensagens, além da Play Store e dos serviços Google necessários para ela. Por isso, os pacotes de comunicação e `com.android.vending`, `com.google.android.gms`, `com.google.android.gsf` e `com.google.android.gsf.login` não aparecem na lista de remoção.

```powershell
$dapRemoverPacotes = @(
  "com.sec.android.app.clockpackage", "com.android.deskclock",
  "com.sec.android.app.popupcalculator", "com.android.calculator2",
  "com.samsung.android.app.spage", "com.samsung.android.app.tips",
  "com.samsung.android.bixby.agent", "com.samsung.android.bixby.wakeup",
  "com.samsung.android.game.gamehome", "com.samsung.android.game.gametools",
  "com.samsung.android.arzone", "com.sec.android.app.samsungapps",
  "com.google.android.googlequicksearchbox", "com.google.android.youtube",
  "com.google.android.apps.youtube.music", "com.google.android.apps.maps",
  "com.google.android.gm", "com.google.android.apps.photos",
  "com.google.android.apps.docs", "com.google.android.apps.nbu.files",
  "com.google.android.apps.tachyon", "com.google.android.apps.books",
  "com.google.android.videos", "com.google.android.music",
  "com.google.android.apps.magazines", "com.google.android.calendar",
  "com.google.android.apps.walletnfcrel", "com.google.android.apps.translate",
  "com.google.android.keep", "com.google.android.play.games",
  "com.google.android.apps.wellbeing", "com.google.android.apps.chromecast.app",
  "com.google.android.apps.podcasts", "com.google.android.apps.subscriptions.red"
)
foreach ($dapPacote in $dapRemoverPacotes) {
  adb shell pm uninstall --user 0 $dapPacote
}
```

Para reativar um app de fábrica removido do usuário, use `adb shell cmd package install-existing --user 0 NOME.DO.PACOTE`. Exemplo para a Play Store: `adb shell cmd package install-existing --user 0 com.android.vending`. Reinicie o aparelho depois de aplicar a lista. Faça uma remoção por vez e confira chamadas, SMS e permissões antes de remover mais pacotes.
