# Como recriar o projeto do zero

Este guia parte de um computador limpo e termina no APK instalado. O projeto só foi compilado no Ubuntu dentro do Windows (WSL); outro Linux deve servir, mas não foi testado. Reserve cerca de 15 GB de disco, contando o Android SDK. Este guia foi conferido em 24 de dezembro de 2026, a partir de uma cópia nova deste repositório: com as ferramentas já instaladas, a primeira compilação levou cerca de 10 minutos em um PC de 8 núcleos.

## 1. Preparar o Linux

No Windows, abra o PowerShell como administrador, rode `wsl --install -d Ubuntu` e reinicie. Dentro do Ubuntu:

```bash
sudo apt-get update
sudo apt-get install -y build-essential cmake ninja-build clang libclang-dev pkg-config nasm curl unzip zip git patch python3 openjdk-21-jdk-headless
```

## 2. Instalar o Rust

```bash
curl -fsSL https://sh.rustup.rs | sh -s -- -y
. ~/.cargo/env
```

## 3. Instalar o Android SDK e o NDK

Baixe os "Command line tools" para Linux em <https://developer.android.com/studio#command-line-tools-only>, extraia em `~/sdk/cmdline-tools/latest` e rode:

```bash
export ANDROID_HOME=$HOME/sdk
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-37.0" "build-tools;36.0.0" "platform-tools" "ndk;29.0.14206865"
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/29.0.14206865
```

## 4. Baixar o código

Baixe para dentro do Linux, não em `/mnt/c`, que é muito mais lento.

```bash
git clone https://github.com/davidsonpsoares-oss/capcraft-br-editor.git
cd capcraft-br-editor/src
rustup toolchain install
rustup target add aarch64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
```

## 5. Montar as bibliotecas (só na primeira vez)

```bash
scripts/ffmpeg-mobile.sh aarch64-linux-android
scripts/sherpa-mobile.sh aarch64-linux-android
```

## 6. Gerar o APK

```bash
eval "$(scripts/mobile-env.sh aarch64-linux-android)"
cd crates/capcraft-android/android
./gradlew assembleRelease -Pcapcraft.br=true -Pcapcraft.final=true
```

O arquivo sai em `app/build/outputs/apk/release/app-release.apk`.

As opções: `capcraft.br` liga a versão brasileira, `capcraft.final` usa o nome de pacote `br.com.capcraft.editor` e `capcraft.teste=true` cria um aplicativo separado, para testar sem mexer no instalado.

## 7. Assinatura

Sem uma chave configurada, o APK é assinado com a chave de teste do Android. Para usar a sua, defina antes do passo 6:

```bash
export CAPCRAFT_KEYSTORE=/caminho/da/sua-chave.jks
export CAPCRAFT_KEYSTORE_PASSWORD=...
export CAPCRAFT_KEY_ALIAS=...
export CAPCRAFT_KEY_PASSWORD=...
```

O Android só atualiza um aplicativo por cima se a versão nova tiver **a mesma assinatura**. A chave oficial não está neste repositório, e nunca deve estar. Quem compila com outra chave precisa desinstalar o aplicativo antes, o que apaga os projetos salvos nele.

## 8. Testes

```bash
# interface, em src/crates/capcraft-android/android
./gradlew :app:testDebugUnitTest -Pcapcraft.br=true

# motor, em src
cargo test -p concat-project --lib
```

Os testes de `concat-media`, `concat-host` e `concat-export` também precisam de um FFmpeg 8.1 de desenvolvimento instalado no computador; sem ele, falham por falta do ambiente.
