# IA Robot — Android offline

Protótipo v0.1.12 para Moto G06, em Kotlin + C++ (arm64-v8a). Inspirado em robôs de companhia, sem atuadores externos. **Ainda não é uma versão final validada em uso prolongado.**

## Compilar
- Android Studio com JDK 17, SDK 35, NDK 27.2.12479018 e CMake 3.22.1.
- Gradle 8.10.2 instalado: `gradle :app:testDebugUnitTest :app:assembleRelease`.
- Use **Release** para medir velocidade. O APK Debug deixa a inferência C++ sem otimizações de produção.
- Abra a raiz no Android Studio e sincronize. A primeira compilação baixa dependências e o código llama.cpp fixado por SHA.
- APK: `app/build/outputs/apk/release/app-release.apk`.
- GitHub Actions: workflow Android CI produz artefato ZIP contendo o APK Release.
- A instalação exige Android com ABI arm64-v8a. Confirme com `adb shell getprop ro.product.cpu.abilist`.

## Primeiro uso
1. Baixe um GGUF de texto Qwen3.5-0.8B Q4_K_M ou Qwen3-0.6B Q4_K_M e copie para o celular. Pesos não incluídos. Confira origem, licença e hash do arquivo com seu fornecedor.
2. Abra o aplicativo em paisagem, toque em **Modelo** e selecione o arquivo. O arquivo será copiado ao armazenamento privado; reserve espaço para a cópia.
3. Autorize o microfone. Com o aplicativo aberto, o Vosk mantém um fluxo local contínuo sem encerrar e reabrir a captura a cada pausa. Diga **“Nilo”** para chamar; diga **“Nilo, [pedido]”** para conversar. Fala sem “Nilo” é descartada. Ao tocar **Falar**, diga o pedido diretamente. **Parar** pausa.
4. **Texto** permite conversar. **Dados** exibe RAM, temperatura de bateria, tempo até primeiro token, tokens/s e benchmark.
5. O reconhecimento usa o Vosk e um modelo português pequeno empacotado no APK; não depende do pacote de voz do Android nem de rede. O modelo usa memória adicional (aproximadamente 300 MB segundo o projeto Vosk). Se o reconhecimento contínuo falhar ao carregar, o app tenta o serviço Android on-device. A captura contínua ainda pausa ao sair do app ou apagar a tela; serviço de microfone em primeiro plano e notificação persistente ficam para a próxima etapa.
6. A voz de saída só usa uma voz portuguesa local instalada, sem fallback para voz de rede.
7. **Câmera** ativa detecção local de faces e direcionamento dos olhos, sem identificação biométrica ou gravação de imagens.
8. **Ajustes** configura nome, estilo/bordões, memória declarada e o prefixo de pensamento Qwen3/3.5. O app usa 2 threads na geração e 4 no processamento do prompt.
9. Teste em modo avião. O app não deve usar rede; a obtenção inicial dos modelos e vozes é externa.

## Implementado no código
- Rosto Canvas procedural com piscadas, olhar suave, expressões de estado, toque e repouso.
- Humor por 10 segundos após afeto, cutucão no olho ou xingamento; olhos vermelhos e `#` quando fica bravo, com barra de emoção e fala curta sem chamar o modelo.
- Sensores de luminosidade e acelerômetro para dormir no escuro à noite e acordar com luz ou chacoalhão. Um pequeno evento de sujeira aparece após alguns minutos acordado; toque para limpar.
- Motor instintivo separado da inferência; carregamento, inferência CPU e cancelamento por JNI.
- Geração incremental fora da interface, contexto 512 e até 48 tokens; prompt ChatML para Qwen com `/no_think`; build arm64 Release com kernels Arm KleidiAI disponíveis; câmera é pausada durante a inferência.
- Histórico local de até 200 conversas, com busca simples por palavras e poucos trechos lembrados no prompt. Conversas permanecem no aparelho; **Ajustes → Apagar histórico de conversas** remove o histórico. A memória declarada pode ser editada ou limpa separadamente.
- Humor rápido de 10 segundos separado do humor geral de 24 horas: cada carinho, conversa, xingamento, cutucão no olho ou susto cria um ajuste com expiração própria em 24 horas. Os ajustes são guardados localmente sem acelerar o desgaste nas gravações; mais de dez incômodos deixam o Nilo bravo e limitam a barra até carinho suficiente ou sono. Períodos longos sem conversa também reduzem a barra. Depois de dormir, acorda feliz com 80% e zera os incômodos.
- Câmera opt-in, detecção ML Kit empacotada localmente, sem armazenamento de imagens.
- Diagnóstico e testes unitários iniciais.

## Limitações / próximos passos
- O GGUF Qwen3-0.6B Q4_K_M gerou texto offline. O Release registrou 8,84 tokens/s numa execução do Moto G06; é uma amostra curta, não garantia de velocidade constante. A configuração usa KleidiAI arm64, lote do prompt 128, duas threads de geração, quatro threads de prompt, janela 512 e limite de 48 tokens.
- O Vosk mantém `AudioRecord` aberto e não reinicia após cada silêncio. O teste de escuta real deve confirmar palavra de chamada, descarte de conversa alheia, ruído ambiente, consumo de bateria e disputa de CPU/RAM com o GGUF. Ainda falta levar o fluxo a um serviço de microfone em primeiro plano para continuar com a tela apagada.
- TTS começa ao final da resposta, não por frases. A palavra de chamada é o nome configurado; VAD próprio e escuta em segundo plano ainda não foram integrados.
- A memória atual recupera conversas por palavras-chave; ainda não resume histórias nem extrai fatos semânticos automaticamente. Identificação de pessoas, gestos avançados e falas autônomas não estão implementados; emoções e rotina de tamagotchi são simuladas por regras simples.
- Contexto e formato de prompt são específicos dos Qwen de texto; outros GGUFs não são garantidos. Não usar VLM ou projector.
- O aplicativo é de primeiro plano; não é um serviço 24/7. Ver docs/VALIDACAO.md.
- A interface futura para servomotores ainda não está ligada a hardware; não existe controle de movimento físico.
- Licenças de dependências e pesos devem ser auditadas antes de distribuir publicamente; Vosk e o modelo português estão listados em `docs/THIRD_PARTY_NOTICES.md`.

## Referências
- https://github.com/ggml-org/llama.cpp
- https://huggingface.co/Qwen/Qwen3.5-0.8B
- https://huggingface.co/Qwen/Qwen3-0.6B
- https://alphacephei.com/vosk/models
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developers.google.com/ml-kit/vision/face-detection/android
