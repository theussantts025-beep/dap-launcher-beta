# DAP Launcher Beta

O DAP Launcher é uma tela inicial Android feita para deixar a música no centro da experiência. O projeto mira especialmente celulares mais antigos e combina player em tela cheia, biblioteca local e acesso aos aplicativos instalados.

## Benefícios e recursos

- **Tela de música:** capa em destaque, título, artista, progresso, volume e controles.
- **Visual adaptativo:** gradiente baseado nas cores da capa; barras de status e navegação acompanham o tema.
- **Biblioteca local:** reprodução offline de faixas do aparelho, importação de áudio e filtro de MP3.
- **Controles:** fila, avançar, voltar, pausar, repetição, aleatório e controle pela notificação.
- **Players externos:** pode mostrar faixa e controles quando o Android e o outro app disponibilizam uma sessão de mídia.
- **Letras:** pode ler letras fornecidas pelo player, incorporadas ao MP3 ou importadas em formato LRC. Há opções de romanização e tradução.
- **Celulares modestos:** capas e ícones carregam em segundo plano e o cache é limitado para reduzir o uso de memória. O desempenho depende do aparelho.

## Instalar no celular

1. Baixe o [APK beta](https://github.com/theussantts025-beep/dap-launcher-beta/raw/refs/heads/main/DAP-Launcher-Beta-debug.apk) no celular.
2. Abra o arquivo. Se solicitado, permita ao navegador ou gerenciador de arquivos instalar apps.
3. Confirme e abra **DAP Launcher**.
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

O script gera `app/build/outputs/apk/debug/DAP-Launcher-Beta-debug.apk` e usa uma chave de depuração local. Para atualizar uma instalação existente, mantenha a mesma chave de assinatura.

Código-fonte: [DAP-Launcher-Beta-Source.zip](https://github.com/theussantts025-beep/dap-launcher-beta/blob/main/DAP-Launcher-Beta-Source.zip).
