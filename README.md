# IA Robot — Android offline

Protótipo v0.1.0 para Moto G06, em Kotlin + C++ (arm64-v8a). Inspirado em robôs de companhia, sem atuadores externos. **Não é uma versão final validada no aparelho.**

## Compilar
- Android Studio com JDK 17, SDK 35, NDK 27.2.12479018 e CMake 3.22.1.
- Gradle 8.10.2 instalado: `gradle :app:testDebugUnitTest :app:assembleDebug`.
- Abra a raiz no Android Studio e sincronize. A primeira compilação baixa dependências e o código llama.cpp fixado por SHA.
- APK: `app/build/outputs/apk/debug/app-debug.apk`.
- GitHub Actions: workflow Android CI, quando habilitado, produz artefato ZIP contendo o APK de debug.
- A instalação exige Android com ABI arm64-v8a. Confirme com `adb shell getprop ro.product.cpu.abilist`.

## Primeiro uso
1. Baixe um GGUF de texto Qwen3.5-0.8B Q4_K_M ou Qwen3-0.6B Q4_K_M e copie para o celular. Pesos não incluídos. Confira origem, licença e hash do arquivo com seu fornecedor.
2. Abra o aplicativo em paisagem, toque em **Modelo** e selecione o arquivo. O arquivo será copiado ao armazenamento privado; reserve espaço para a cópia.
3. **Texto** permite conversar. **Dados** exibe RAM, temperatura de bateria, tempo até primeiro token, tokens/s e benchmark.
4. **Falar** usa exclusivamente reconhecimento Android on-device (API 31+), se o serviço e idioma estiverem instalados. Sem disponibilidade, use Texto. A voz de saída só usa uma voz portuguesa local instalada, sem fallback para voz de rede.
5. **Câmera** ativa detecção local de faces e direcionamento dos olhos, sem identificação biométrica ou gravação de imagens.
6. **Ajustes** configura nome (provisório Nilo), memória declarada e 2/4/6/8 threads. Para Qwen2.5, desmarque o prefixo de pensamento Qwen3/3.5.
7. Teste em modo avião. O aplicativo não declara permissão INTERNET; a obtenção inicial dos modelos e vozes é externa.

## Implementado no código
- Rosto Canvas procedural com piscadas, olhar suave, expressões de estado, toque e repouso.
- Motor instintivo separado da inferência; carregamento, inferência CPU e cancelamento por JNI.
- Geração incremental de texto, contexto 1024 e até 80 tokens; prompt ChatML específico para Qwen.
- Memória declarada persistente e último diálogo curto em RAM.
- Câmera opt-in, detecção ML Kit empacotada localmente, sem armazenamento de imagens.
- Diagnóstico e testes unitários iniciais.

## Limitações / próximos passos
- Compilação, compatibilidade dos pesos e desempenho real devem ser confirmados; nenhum benchmark físico foi realizado.
- STT Android depende do serviço offline e idioma instalados. Vosk/Sherpa e Piper próprios ainda não integrados.
- TTS começa ao final da resposta, não por frases. Sem wake word, VAD próprio ou escuta contínua.
- Sem memória semântica, identificação de pessoas, gestos avançados ou falas autônomas; estado emocional é simulado.
- Contexto e formato de prompt são específicos dos Qwen de texto; outros GGUFs não são garantidos. Não usar VLM ou projector.
- O aplicativo é de primeiro plano; não é um serviço 24/7. Ver docs/VALIDACAO.md.
- Licenças das dependências e pesos devem ser auditadas antes de distribuir publicamente.

## Referências
- https://github.com/ggml-org/llama.cpp
- https://huggingface.co/Qwen/Qwen3.5-0.8B
- https://huggingface.co/Qwen/Qwen3-0.6B
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developers.google.com/ml-kit/vision/face-detection/android
