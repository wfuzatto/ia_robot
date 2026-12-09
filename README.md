# IA Robot — Android offline

Protótipo v0.1.1 para Moto G06, em Kotlin + C++ (arm64-v8a). Inspirado em robôs de companhia, sem atuadores externos. **Não é uma versão final validada no aparelho.**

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
3. Autorize o microfone. Com o aplicativo aberto, a escuta local começa automaticamente e reinicia após silêncio ou falha do serviço. Diga **“Nilo”** para chamar; diga **“Nilo, [pedido]”** para conversar. Ao tocar **Falar**, diga o pedido diretamente, sem precisar dizer “Nilo”. **Parar** pausa.
4. **Texto** permite conversar. **Dados** exibe RAM, temperatura de bateria, tempo até primeiro token, tokens/s e benchmark.
5. O reconhecimento de voz usa o serviço Android on-device (API 31+) e o idioma português instalado. Se indisponível, use Texto. A escuta contínua funciona enquanto o aplicativo está em primeiro plano; escuta em segundo plano com tela apagada ainda exige um serviço de microfone em primeiro plano e notificação persistente.
6. A voz de saída só usa uma voz portuguesa local instalada, sem fallback para voz de rede.
7. **Câmera** ativa detecção local de faces e direcionamento dos olhos, sem identificação biométrica ou gravação de imagens.
8. **Ajustes** configura nome (provisório Nilo), memória declarada e 2/4/6/8 threads. Para Qwen2.5, desmarque o prefixo de pensamento Qwen3/3.5. No Moto G06, 2 threads são o padrão para começar; compare pelo diagnóstico antes de mudar.
9. Teste em modo avião. O app não deve usar rede; a obtenção inicial dos modelos e vozes é externa.

## Implementado no código
- Rosto Canvas procedural com piscadas, olhar suave, expressões de estado, toque e repouso.
- Motor instintivo separado da inferência; carregamento, inferência CPU e cancelamento por JNI.
- Geração incremental de texto, contexto 1024 e até 48 tokens; prompt ChatML específico para Qwen; build arm64 com kernels Arm KleidiAI disponíveis.
- Histórico local de até 200 conversas, com busca simples por palavras e poucos trechos lembrados no prompt. Conversas permanecem no aparelho; **Ajustes → Apagar histórico de conversas** remove o histórico. A memória declarada pode ser editada ou limpa separadamente.
- Câmera opt-in, detecção ML Kit empacotada localmente, sem armazenamento de imagens.
- Diagnóstico e testes unitários iniciais.

## Limitações / próximos passos
- O GGUF Qwen3-0.6B Q4_K_M carregou no Moto G06 e gerou texto offline, mas o usuário confirmou demora excessiva. A compilação 0.1.1 ativa KleidiAI para arm64, aumenta o lote de processamento do prompt, inicia com 2 núcleos e limita respostas a 48 tokens; é necessário medir de novo no aparelho para confirmar o ganho.
- STT contínuo depende do serviço e pacote de idioma offline do Android. O app retenta após silêncio e desconexão, mas por enquanto só escuta enquanto está em primeiro plano; Vosk/Sherpa ainda não foram integrados.
- TTS começa ao final da resposta, não por frases. A palavra de chamada é o nome configurado; VAD próprio e escuta em segundo plano ainda não foram integrados.
- A memória atual recupera conversas por palavras-chave; ainda não resume histórias nem extrai fatos semânticos automaticamente. Identificação de pessoas, gestos avançados e falas autônomas não estão implementados; estado emocional é simulado.
- Contexto e formato de prompt são específicos dos Qwen de texto; outros GGUFs não são garantidos. Não usar VLM ou projector.
- O aplicativo é de primeiro plano; não é um serviço 24/7. Ver docs/VALIDACAO.md.
- Licenças das dependências e pesos devem ser auditadas antes de distribuir publicamente.

## Referências
- https://github.com/ggml-org/llama.cpp
- https://huggingface.co/Qwen/Qwen3.5-0.8B
- https://huggingface.co/Qwen/Qwen3-0.6B
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developers.google.com/ml-kit/vision/face-detection/android
