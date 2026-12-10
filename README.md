# IA Robot — Android offline

Protótipo Preview 0.1.68 para Moto G06, em Kotlin + C++ (arm64-v8a). Inspirado em robôs de companhia, sem atuadores externos. **Ainda não é uma versão final validada em uso prolongado.**

## Compilar
- Android Studio com JDK 17, SDK 35, NDK 27.2.12479018 e CMake 3.22.1.
- Gradle 8.10.2 instalado: `gradle :app:testDebugUnitTest :app:assembleRelease`.
- Use **Release** para medir velocidade. O APK Debug deixa a inferência C++ sem otimizações de produção.
- Abra a raiz no Android Studio e sincronize. A primeira compilação baixa dependências e o código llama.cpp fixado por SHA.
- APK: `app/build/outputs/apk/release/app-release.apk`.
- GitHub Actions: workflow Android CI produz APKs Release e Preview. O Preview usa identificadores separados e pode ser instalado ao lado da versão normal sem remover seus dados; preferências e modelo importado são separados. A variante `previewModesVoice` do Preview 0.1.67 usa `br.com.iarobot.preview167`; `previewModesVoice168` usa `br.com.iarobot.preview168`; `previewVoiceReset` usa `br.com.iarobot.preview169` para testar a correção de eco sem substituir o .168 instalado nem apagar seu GGUF/histórico.
- Atualizações instaláveis precisam ser assinadas sempre pela mesma chave privada. Sem essa chave, o CI usa a chave Debug temporária apenas para testes descartáveis. Crie uma chave local com `keytool -genkeypair -keystore ia-robot-release.jks -alias ia-robot -keyalg RSA -keysize 4096 -validity 10000` e cadastre no GitHub Actions os secrets `IA_ROBOT_RELEASE_KEYSTORE_BASE64`, `IA_ROBOT_RELEASE_STORE_PASSWORD`, `IA_ROBOT_RELEASE_KEY_ALIAS` e `IA_ROBOT_RELEASE_KEY_PASSWORD`. Nunca envie o keystore ou senhas ao repositório nem os perca; um APK assinado por outra chave não atualiza o app instalado.
- A instalação exige Android com ABI arm64-v8a. Confirme com `adb shell getprop ro.product.cpu.abilist`.

## Primeiro uso
1. Baixe um GGUF de texto Qwen3.5-0.8B Q4_K_M ou Qwen3-0.6B Q4_K_M e copie para o celular. Pesos não incluídos. Confira origem, licença e hash do arquivo com seu fornecedor.
2. Abra o aplicativo em paisagem, toque em **Modelo** e selecione o arquivo. O arquivo será copiado ao armazenamento privado; reserve espaço para a cópia.
3. Autorize o microfone e a notificação de escuta. O Vosk mantém um fluxo local contínuo sem encerrar e reabrir a captura a cada pausa. Diga **“Nilo, [pedido]”** para conversar; se chamar apenas **“Nilo”**, ele aguarda o pedido seguinte por 15 segundos. Em chamadas normais, fala sem “Nilo” é descartada. Para piadas explícitas, o app recupera também “Ei/Em” sem o nome e as confusões “Nino/Milo” do nome Nilo; outros pedidos continuam exigindo a chamada. Ao tocar **Falar**, diga o pedido diretamente. **Parar** ou a ação da notificação encerra a escuta.
4. **Texto** permite conversar. **Dados** exibe RAM, temperatura de bateria, tempo até primeiro token, tokens/s e benchmark.
5. O reconhecimento usa o Vosk e um modelo português pequeno empacotado no APK; não depende do pacote de voz do Android nem de rede. O modelo usa memória adicional (aproximadamente 300 MB segundo o projeto Vosk). Um serviço de microfone em primeiro plano mantém a escuta ao alternar de app e apagar a tela. Respostas rápidas e falas programadas funcionam sem GGUF; perguntas gerais usam a LLM apenas quando ela está ativada e o modelo foi importado. Fora da tela, o serviço também fala a resposta quando há uma voz portuguesa local instalada; sem ela, mantém a resposta em texto na notificação.
6. A fala usa somente uma voz portuguesa instalada no Android, sem fallback para rede. No segundo plano, o mecanismo de TTS é iniciado apenas quando há uma resposta; a voz personalizada inspirada no TARS continua adiada até medirmos CPU, RAM e bateria.
7. **Câmera** ativa detecção local de faces e direcionamento dos olhos, sem identificação biométrica ou gravação de imagens.
8. **Ajustes** configura nome, estilo/bordões, memória declarada e o prefixo de pensamento Qwen3/3.5. O app usa 2 threads na geração e 4 no processamento do prompt.
9. Teste em modo avião. O app não deve usar rede; a obtenção inicial dos modelos e vozes é externa.

## Implementado no código
- Rosto Canvas procedural com piscadas, olhar suave, expressões de estado, toque e repouso.
- Humor por 10 segundos após afeto, cutucão no olho ou xingamento; as falas de reação somem ao fim desse período e a tela volta ao standby. Olhos vermelhos e `#` quando fica bravo, com barra de emoção e fala curta sem chamar o modelo.
- Sensores de luminosidade e acelerômetro para dormir no escuro à noite e acordar com luz ou chacoalhão. O tamagotchi faz sujeira no máximo uma vez a cada 24 horas; toque para limpar e aguarde o próximo ciclo diário.
- No modo Tamagotchi, aproximar a mão do sensor de proximidade por 650 ms provoca uma reação carinhosa com um tom curto. Funciona apenas com o app aberto e acordado, ignora início no escuro/bolso e limita reações a uma a cada 15 segundos; não detecta pessoas no cômodo.
- Motor instintivo separado da inferência; carregamento, inferência CPU e cancelamento por JNI.
- Geração incremental fora da interface, contexto 512 e até 48 tokens; prompt ChatML para Qwen com `/no_think`; build arm64 Release com kernels Arm KleidiAI disponíveis; câmera é pausada durante a inferência.
- Histórico local de até 1.000 conversas, com busca simples por palavras e poucos trechos lembrados no prompt. Conversas permanecem no aparelho; **Ajustes → Apagar histórico de conversas** remove o histórico. A memória declarada pode ser editada ou limpa separadamente.
- Aprendizado local por regras simples: reconhece afirmações explícitas como “me chamo…”, “moro em…”, “trabalho como…”, “gosto de…” e nomes de pais, irmãos, filhos, parceiros, avós e pets. Perguntas factuais claras consultam o SQLite e recebem resposta instantânea; perguntas abertas levam fatos relevantes e trechos do diário à LLM. O diário conserva e pesquisa até 1.000 conversas, com termos sem sensibilidade a acentos. Perguntas pessoais com correspondência forte recebem uma citação do relato original guardado, sem depender da LLM pequena para reconstruir os detalhes; isso não treina seus pesos. **Ajustes → Ver o que aprendi** mostra fatos e bordões guardados sem expor o diário inteiro; **Apagar histórico de conversas** apaga conversas e aprendizados. Também aprende bordões por instruções como “quando eu disser banana, responda macaco” e responde a essa frase sem carregar a LLM, inclusive sem GGUF. Não envia nem sincroniza esses dados.
- Humor rápido de 10 segundos separado do humor geral de 24 horas: cada carinho, conversa, xingamento, cutucão no olho ou susto cria um ajuste com expiração própria em 24 horas. Os ajustes são guardados localmente sem acelerar o desgaste nas gravações; mais de dez incômodos deixam o Nilo bravo e mudam o tom das respostas, sem desligar o reconhecimento de voz. Após quinze incômodos ele se esconde por dez segundos, mas continua ouvindo. Inclinar bastante o celular faz o rosto escorregar para o lado e soltar um gritinho. Períodos longos sem conversa também reduzem a barra. Depois de dormir, acorda feliz com 80% e zera os incômodos. A barra diária também muda o jeito das respostas locais: mais animado quando feliz, mais rabugento quando emburrado, sempre sem ofender o usuário.
- Serviço Android de microfone em primeiro plano com notificação persistente, sensores de luz e movimento em segundo plano e captura contínua durante fala/inferência. No Preview 0.1.68, um callback do Android monitora a sessão exata do Vosk e sinaliza na tela/notificação quando o sistema silencia o microfone. O .168 foi iniciado no Moto G06 e a sessão observada estava ativa, sem silenciamento; ainda falta validar a chamada por fala. Durante o TTS, resultados são descartados; ao terminar, o estado do Vosk é redefinido na thread de leitura antes de voltar a aceitar transcrições, sem reabrir o microfone. A captura pausa durante o sono. Erros de leitura usam espera crescente (1, 2, 4… até 30 segundos), que volta a 1 segundo após 30 segundos estáveis, e callbacks de sessões antigas são descartados.
- Modelo llama.cpp mantido em uma única instância JNI e uma fila compartilhada entre a tela e o serviço; perguntas gerais reutilizam o GGUF já carregado, registram a conversa na memória local e atualizam a notificação. Piadas e respostas programadas continuam disponíveis enquanto o GGUF carrega ou não foi importado.
- Câmera opt-in, detecção ML Kit empacotada localmente, sem armazenamento de imagens.
- Porta futura de servo testada sem hardware: valida canais, limites de ângulo e duração e oferece parada de emergência; não envia comandos até integrar um transporte USB/Bluetooth.
- Diagnóstico e testes unitários iniciais.

## Limitações / próximos passos
- O GGUF Qwen3-0.6B Q4_K_M gerou texto offline. No Preview 0.1.42 do Moto G06, uma amostra de 20 tokens registrou TTFT de 3,622 s e 11,78 tokens/s, com 1.274 MB de RAM livre, bateria a 28 °C e estado térmico 0. A configuração usa KleidiAI arm64 e instruções ARMv8.2-A dotprod/FP16 confirmadas no G06, lote do prompt 128, duas threads de geração, quatro threads de prompt, contexto 512 e limite de 48 tokens. A amostra curta não garante velocidade constante.
- O teste prolongado ainda precisa confirmar palavra de chamada com a tela apagada, descarte de conversa alheia, ruído ambiente, consumo de bateria e disputa de CPU/RAM com o GGUF. A captura continua durante a inferência e pausa para TTS e sono; a câmera fica desligada enquanto o GGUF gera tokens.
- A voz de saída local também pode ser usada com a tela apagada se o Moto tiver uma voz portuguesa instalada. Medir CPU, RAM e bateria durante as respostas faladas no segundo plano; a voz inspirada no TARS segue adiada.
- O Preview 0.1.59 inclui extração de relações familiares, seleção de fatos conforme a pergunta, revisão do que foi aprendido e resposta direta para perguntas factuais. Respostas programadas também entram no diário com a LLM desligada. O Preview 0.1.60 acrescenta um pico RMS rolante de 5 segundos; o Preview 0.1.61 calcula RMS agregado por segundo, preserva precisão abaixo de 1% e amplia **Falar** para 15 segundos. O Preview 0.1.62 busca lembranças em todo o diário retido e encontra termos mesmo quando a pergunta e o relato diferem nos acentos. O Preview 0.1.63 responde com trechos originais do diário quando a pergunta recupera uma história pessoal. O Preview 0.1.64 mantém a interface em **Escutando** quando o áudio reconhecido não contém a chamada; fragmentos ficam somente em **Dados**, e a resposta anterior não é apagada. O Preview 0.1.65 recupera pedidos explícitos de piada quando o Vosk transcreve Nilo como “Nino” ou “Milo”. O Preview 0.1.66 restaura o rótulo de standby depois da resposta e mostra por pouco tempo quando uma fala foi descartada por não conter a chamada. O Preview 0.1.67 guarda uma chamada reconhecida durante a carga do GGUF e retoma a aceitação de resultados se o TTS travar. O Preview 0.1.68 exibe quando o Android silencia ou libera a sessão de áudio. No Moto G06, o Preview 0.1.68 foi instalado e iniciado; a sessão observada estava ativa e sem silenciamento. Uma inferência textual local gerou 18 tokens com TTFT de 2,922 s e 11,36 tokens/s. Ainda falta validar chamada, transcrição e resposta com fala real.
- O aprendizado automático é intencionalmente conservador: só guarda fatos quando reconhece frases explícitas em português, por regras locais. Ainda não resume histórias longas, aprende fatos implícitos nem altera o próprio modelo; emoções e rotina de tamagotchi são regras leves.
- Contexto e formato de prompt são específicos dos Qwen de texto; outros GGUFs não são garantidos. Não usar VLM ou projector.
- A escuta em segundo plano funciona enquanto o serviço permanece ativo; palavra de chamada, sensores de sono, consumo de bateria e operação 24/7 ainda precisam de validação prolongada no Moto G06.
- A interface futura para servomotores ainda não está ligada a hardware; não existe controle de movimento físico.
- Licenças de dependências e pesos devem ser auditadas antes de distribuir publicamente; Vosk e o modelo português estão listados em `docs/THIRD_PARTY_NOTICES.md`.

## Referências
- https://github.com/ggml-org/llama.cpp
- https://huggingface.co/Qwen/Qwen3.5-0.8B
- https://huggingface.co/Qwen/Qwen3-0.6B
- https://alphacephei.com/vosk/models
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developers.google.com/ml-kit/vision/face-detection/android




