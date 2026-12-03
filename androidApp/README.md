# AniGUI para Android

Cliente Android nativo do AniGUI, feito em Kotlin, Jetpack Compose e Material Design 3. O módulo `androidApp` funciona ao lado do cliente desktop Rust e não altera sua build. A versão desta linha é 1.1.0 (versionCode 4).

## O que está implementado

O aplicativo autentica com Discord via OAuth PKCE/Supabase, mantém a sessão cifrada pelo Android Keystore e navega pelas pastas e arquivos remotos. Há busca, favoritos, downloads gerenciados pelo `DownloadManager`, feedback háptico e transições de navegação. A aparência respeita o tema do Android ou pode ser fixada em claro/escuro.

A reprodução usa AndroidX Media3/ExoPlayer. O app apresenta controles de reprodução e busca na linha do tempo, fullscreen imersivo com retorno pelo botão Voltar, seleção de faixas de áudio e legendas quando o arquivo as expõe, além de encaminhamento para um player externo. O vídeo e os downloads usam os decodificadores disponíveis no aparelho. Compatibilidade com MKV, codecs, formatos de legendas e encaminhamento de headers/cookies para aplicativos externos varia entre dispositivos e players.

## TV Samsung S90C

O modo de transcodificação no telefone para produzir um link com legenda queimada **ainda não está implementado nesta versão**. A estratégia de menor risco é converter primeiro para um MP4 final H.264/AAC, SDR e até 1080p, e então disponibilizá-lo na rede local. A API Media3 Transformer é adequada à exportação de arquivo, não a um serviço HLS ao vivo. A transcodificação pode consumir bastante bateria e aquecer o telefone, mesmo com aceleração por hardware.

As especificações públicas da Samsung não garantem que o navegador integrado da S90C reproduza qualquer URL HLS local. A reprodução em rede deve ser validada na TV física e no firmware da unidade. O APK não foi testado em uma S90C; não prometa que um link HTTP local funcionará no navegador sem esse teste. Também não foi implementado servidor DLNA ou fluxo de transmissão para TV.

## Compilar

Requisitos: JDK 17, Android SDK Platform 36, Android Build Tools 35.0.0 ou compatíveis. O projeto usa Android Gradle Plugin 8.10.1 e Gradle 8.11.1.

```bash
./gradlew :androidApp:assembleDebug
```

O APK debug fica em `androidApp/build/outputs/apk/debug/androidApp-debug.apk`. Para gerar release com R8 e remoção de recursos não utilizados:

```bash
./gradlew :androidApp:assembleRelease
```

O build release não é assinado até configurar uma chave de publicação. Não compartilhe keystores nem credenciais no repositório.

## Login e teste em dispositivo

Instale o APK e use **Continuar com Discord**. Depois de autorizar, a página de retorno tenta reabrir o AniGUI. Se o navegador bloquear a abertura automática, toque em **Abrir AniGUI**. O callback local usa a porta TCP 3000, que precisa estar livre. O redirect `http://localhost:3000/auth/callback` também precisa estar permitido na configuração de autenticação, como no cliente desktop.

O app consulta primeiro o DNS normal do Android. Se falhar especificamente para `auth.twicestans.moe`, usa um IPv4 alternativo atualmente confirmado por DNS público e mantém a validação TLS para o hostname original. Se o servidor mudar de IP, esse fallback precisará ser atualizado; quando o DNS normal funciona, ele continua sendo preferido.

A compilação confirma a integração do código, mas não substitui teste de OAuth com uma conta real, reprodução de codecs em hardware, encaminhamento de headers em players externos ou validação na TV. Antes de publicar, teste autenticação, busca, navegação, rotação, faixas, downloads e a compatibilidade desejada nos aparelhos-alvo.
