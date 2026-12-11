# Protocolo de validação Moto G06

## Aceite da v0.1
- Rodar testes unitários e compilar Release; não medir velocidade usando APK Debug, pois o código nativo fica sem otimizações de produção.
- Confirmar ABI arm64 e RAM física (RAM Boost não conta).
- Instalar, iniciar sem modelo e testar olhos, toque, sono e retorno.
- Confirmar que o fluxo Vosk permanece aberto por pelo menos 10 minutos, descarta conversa sem palavra de chamada, aceita palavra de chamada isolada e pedido na mesma frase, e aceita frase direta após **Falar**. **Parar** deve liberar o microfone; ligar novamente deve retomar sem recriar o modelo.
- Para preservar a instalação existente, instalar o APK Preview (`br.com.iarobot.preview`) lado a lado, conceder permissões e validar serviço/sono sem desinstalar a versão normal. Importar o GGUF novamente no Preview antes de medir resposta local.
- Simular ou reproduzir erro de abertura do microfone/Vosk: confirmar que a tentativa de recuperação espera 1, 2, 4… até 30 segundos, sem ciclos de abre/fecha por segundo, e que o atraso só volta a 1 segundo depois de 30 segundos de captura estável.
- Pausar e retomar a captura enquanto uma sessão anterior está encerrando; confirmar que callbacks atrasados da sessão antiga não param nem reiniciam a sessão atual.
- Confirmar no Moto G06 o uso de RAM após carregar Vosk e GGUF juntos, t/tokens durante geração e temperatura após 15 minutos de fala. O Vosk small costuma usar cerca de 300 MB em execução, além do arquivo de modelo.
- Repetir o teste com tela apagada e após alternar de app; confirmar que a notificação permanece, o fluxo não reinicia, uma chamada sem pedido abre a janela de 15 segundos para a frase seguinte e a resposta local aparece na notificação. Conferir também despertar por luz e acelerômetro. Em Configurações de privacidade, validar que a captura para durante sono e inferência e volta após resposta/despertar.
- Fazer o primeiro teste noturno depois de desbloquear e abrir o app; ele deve iniciar o serviço de sensores enquanto a Activity está visível, entrar em sono e continuar apto a acordar por luz/chacoalhão com a tela apagada.
- Importar GGUF Qwen3.5-0.8B e Qwen3-0.6B separadamente; medir Release com a mesma pergunta. A versão 0.1.3 ativa KleidiAI, lote de prompt 128, 2 threads de geração, 4 de prompt, janela 512 e limite de saída 48 tokens; registrar as métricas antes/depois.
- Registrar TTFT, tokens/s, memória disponível, estado térmico e temperatura da bateria após 1, 5, 15 minutos. Temperatura da bateria não é temperatura da CPU.
- Testar cancelamento e reabertura do app; verificar erros de contexto e GGUF inválido.
- Ativar modo avião; confirmar texto, detecção facial e voz local (se instalada), sem fallback remoto.
- Testar permissões negadas, câmera ligada/desligada e funcionamento simultâneo.
- Metas experimentais: reação visual <100 ms, geração 5–10 t/s, 30 FPS ou mais. Não são medições.
- Interromper testes se houver alerta térmico do aparelho, comportamento instável ou temperatura excessiva.

## Evolução
1. Responder sem abrir a tela, movendo inferência/TTS para serviço somente após medir memória e bateria.
2. Validar regras de sono/wake em Android 14+ e após reinício do aparelho.
3. TTS Piper/Sherpa com fila de frases, interrupção e supressão de eco.
4. Ampliar memória SQLite com resumo da história, fatos editáveis e recuperação semântica.
5. Integrar uma porta de atuadores abstrata antes de escolher hardware e protocolo de servomotores.
6. Testes 24/48/72h antes de operação contínua.

- Confirmar na barra **Humor 24h** que carinho e conversa elevam o valor e xingamentos/cutucões reduzem; acima de dez incômodos, conferir que o Nilo continua reconhecendo a chamada e responde rabugento. Aos quinze, deve se esconder por dez segundos e reaparecer sem parar a escuta. Após dormir e acordar, conferir 80% feliz e zero incômodos.
- Inclinar o celular além de aproximadamente 34° para os lados: o rosto deve escorregar na direção da inclinação e emitir um gritinho curto. Ao voltar para a posição normal, o rosto não deve repetir a animação até nova inclinação.
- Fazer carinho, cutucar um olho e acordar o Nilo; confirmar que as falas de reação somem após 10 segundos e que uma resposta nova não seja apagada pelo temporizador anterior.
- Fechar e reabrir o app durante o período de humor; confirmar que cada interação expira ao completar 24 horas sem o salvamento periódico acelerar a queda.
- Confirmar que o tamagotchi gera no máximo uma sujeira por ciclo de 24 horas, que a pendência continua após fechar/reabrir o app e que limpar inicia a contagem do próximo dia.
- Confirmar que o estilo da resposta local fica animado com humor diário alto e rabugento com humor baixo, também quando a resposta chega pela notificação.
- Contar nome, cidade, trabalho, preferência ou animal de estimação em frases explícitas; após fechar e abrir o app, pedir ao Nilo para lembrar. Confirmar que o histórico é usado offline e que **Apagar histórico de conversas** remove conversas e fatos aprendidos.
- Sem importar GGUF, ensinar “quando eu disser banana, responda macaco”; confirmar o reconhecimento verbal de aprendizado e que “banana” produz “macaco” localmente, após reabrir o app e também pela chamada em segundo plano. Confirmar que **Apagar histórico de conversas** remove o bordão.

## Resultado de campo — Preview 0.1.34 (2026-12-09)
- GitHub Actions runs #42 (v0.1.33), #44 (v0.1.34) e #46 (v0.1.35) concluíram `:app:testDebugUnitTest`, `:app:assembleRelease` e `:app:assemblePreview` com sucesso.
- O APK Preview v0.1.34 foi instalado no Moto G06 e o GGUF de 461 MB foi reimportado de Downloads; o pacote estável `br.com.iarobot` não foi alterado.
- GitHub Actions run #46 concluiu `:app:testDebugUnitTest`, `:app:assembleRelease` e `:app:assemblePreview` para o código v0.1.35. Seu Preview e seu Release compartilham o mesmo certificado estável; o Preview 0.1.34 instalado usa certificado temporário, então requer uma reinstalação única. O APK 0.1.35 foi preparado, mas aguarda o desbloqueio físico do telefone para reinstalar e reimportar o GGUF.
- Moto G06 conectado por ADB; ABI arm64-v8a, RAM total 3.731 MB. Após instalar o Preview e importar novamente o Qwen3-0.6B Q4_K_M, o diagnóstico mostrou o modelo GGUF com 461 MB, Vosk pronto, captura ativa, 1.547 MB de RAM disponíveis, bateria a 32 °C e estado térmico 0.
- Resposta local de texto para “Diga oi em cinco palavras”: “Oi! 🐱🐾”, 6 tokens, TTFT 6.756 ms, total 7.446 ms e 7,25 tokens/s. Amostra curta; não representa desempenho sustentado.
- Benchmark interno repetido no aparelho: 16 tokens, TTFT 8.604 ms, total 10.494 ms e 7,94 tokens/s; exibiu uma resposta e voltou à tela do robô. Confirma que o GGUF responde quando acionado por texto, mas não valida o microfone.
- Memória local: o bordão “quando eu disser banana, responda macaco” continuou respondendo “macaco” após encerrar e reabrir o app. Os dados sintéticos usados nesse teste foram apagados.
- Captura no v0.1.34: após encerrar e reabrir a Activity com GGUF já importado, o diagnóstico mostrou Vosk pronto e `Captura ativa: true`; RAM disponível 1.508 MB, bateria a 31 °C e estado térmico 0. O Android registrou uma sessão `VOICE_RECOGNITION` não silenciada durante o carregamento frio do Qwen, sem evento de parada até a verificação. Isso confirma captura simultânea ao carregamento, mas não substitui o teste acústico da palavra de chamada.
- Captura com tela apagada no Preview 0.1.34: mantive o telefone com a tela desligada por 10 segundos; o Android continuou registrando a mesma sessão `VOICE_RECOGNITION` não silenciada, sem evento de parada. Teste curto de continuidade; ainda não valida chamada falada com tela apagada.
- **Pendente no Moto:** chamada acústica real da palavra de ativação; chamadas com tela apagada; recuperação após erro real do microfone; teste prolongado de bateria e temperatura; movimentos e sono por sensores; ciclo de 24 horas do tamagotchi e TTS. O teste atual confirmou captura Vosk e inferência por texto, mas não substitui uma fala ao microfone.
- Como o certificado do Preview antigo não está disponível, a versão corrigida foi instalada como pacote paralelo `br.com.iarobot.previewcurrent`; o Preview anterior e o pacote estável `br.com.iarobot` permaneceram instalados. O GGUF foi importado novamente na cópia paralela.

## Próxima validação — Preview 0.1.36
- A chamada “conta uma piada” deve receber uma fala offline imediata, mesmo enquanto o GGUF ainda está carregando. O catálogo de respostas curtas evita que a primeira interação de brincadeira pareça travada.
- Para perguntas que exigem o GGUF, o app deve mostrar que ouviu e guardou o pedido, responder quando o carregamento terminar e continuar reutilizando o modelo já carregado nas mensagens seguintes.
- No Preview 0.1.42, o telefone desbloqueado carregou o GGUF e respondeu ao benchmark de texto. A chamada acústica continua pendente até uma pessoa dizer a frase perto do microfone.

## Preview paralelo para migração segura
- O build `previewSafe` usa o pacote `br.com.iarobot.previewsafe`, permitindo instalar uma cópia de teste ao lado do Preview legado e do app estável sem desinstalar nem apagar os dados existentes.
- A cópia nova começa com memória e configurações próprias; ela não consegue ler o banco privado do Preview legado. Manter o app antigo instalado preserva o histórico enquanto a cópia nova é testada.
- Usar esse pacote em aparelhos que ainda tenham o Preview com assinatura antiga. O build `preview` continua reservado a instalações atualizáveis com a assinatura estável atual.

## Memória de histórias — Preview 0.1.37
- O diário offline agora guarda até 1.000 conversas, com mensagens de até 2.000 caracteres, e procura detalhes entre as 500 conversas mais recentes.
- Ao recuperar uma história longa, o trecho incluído no prompt é centrado nas palavras relacionadas à pergunta. Isso mantém o prompt leve sem descartar os detalhes posteriores ao começo da história.
- Contar uma lembrança com o detalhe importante no fim, fechar/reabrir o app e perguntar sobre esse detalhe. Confirmar resposta baseada na lembrança e remoção total pelo comando de apagar histórico.

## Respostas instantâneas — Preview 0.1.38
- Pedidos de piada usam o catálogo offline mesmo depois que o GGUF está pronto; confirmar que não aparece o estado “Pensando localmente”.

## Captura contínua durante geração — Preview 0.1.39
- A captura Vosk permanece ativa durante a inferência em primeiro plano e em segundo plano; a câmera continua desligada durante a geração.
- Dizer uma segunda chamada enquanto Nilo responde deve deixar uma pergunta na fila e atendê-la após terminar a fala atual, sem reiniciar o microfone a cada token ou a cada resposta.
- Conferir chamadas enquanto o app está visível e com a tela apagada, além de confirmar que sono e **Parar** ainda liberam a captura.

## Assinatura para atualizações
- Os logs dos builds GitHub Actions #46, #50 e #51 mostram os campos da chave de assinatura vazios. O fallback de debug assina cada APK com uma chave temporária do runner; uma instalação de outro build pode ser recusada pelo Android.
- Antes de guardar novos dados no pacote `br.com.iarobot.previewsafe`, configurar os quatro secrets `IA_ROBOT_RELEASE_KEYSTORE_BASE64`, `IA_ROBOT_RELEASE_STORE_PASSWORD`, `IA_ROBOT_RELEASE_KEY_ALIAS` e `IA_ROBOT_RELEASE_KEY_PASSWORD` com uma chave permanente. Não registrar nem imprimir os valores nos logs.

## Otimização ARM — Preview 0.1.40
- O `/proc/cpuinfo` do Moto G06 mostra `asimddp` e `asimdhp` nos oito núcleos (seis Cortex-A55 e dois Cortex-A75). O build para este aparelho fixa `armv8.2-a+dotprod+fp16`, mantendo CPU e GPU desligada; verificar com benchmark após instalar.
- A chamada Kotlin agora encaminha explicitamente o limite de uma ou duas threads ao JNI. A geração usa duas threads no app, o prompt usa quatro, o contexto permanece em 512 tokens e a saída em no máximo 48 tokens.
- Repetir o benchmark no Preview 0.1.40 carregando o mesmo GGUF e comparar TTFT, tokens/segundo, temperatura e RAM com os números anteriores. Se aparecer `SIGILL` em outro aparelho ARM64, o APK foi compilado especificamente para as extensões do G06 e não deve ser usado nesse aparelho.

## Expressão após irritação — Preview 0.1.41
- A face vermelha deve durar apenas os 10 segundos da reação curta. Humor diário baixo continua visível na barra e no jeito de responder, mas não deixa a expressão zangada presa à tela.
- Com escuta ativa, confirmar que a face volta a mostrar que está ouvindo quando os 10 segundos acabam, mesmo se o humor diário permanecer baixo.

## Instalação paralela — Preview 0.1.42
- `previewCurrent` usa `br.com.iarobot.previewcurrent` para testar a correção sem atualizar nem remover uma cópia assinada com outra chave.
- O pacote paralelo tem memória e modelo privados; importar novamente o GGUF antes de validar inferência. O Preview original e seus dados ficam instalados.
- Validação física em Moto G06: pacote 0.1.42 instalado sem remover `br.com.iarobot.previewsafe`; modelo Qwen3 0.6B importado e reconhecido com 461 MB; Vosk pronto e captura ativa.
- Benchmark no aparelho: 20 tokens, TTFT 3.622 ms, total 5.235 ms, 11,78 tokens/s; RAM disponível 1.274 MB depois do benchmark, bateria 28 °C e estado térmico 0. A amostra é curta e não compara perguntas idênticas ao benchmark anterior.
- Teste facial: 12 cutucões deixaram a barra diária em 0% e a face vermelha durante a reação; depois de 12 segundos voltou para “Escutando”. No 15º incômodo, escondeu a face por 10 segundos e voltou à escuta.
- Ainda falta a chamada acústica feita por uma pessoa perto do telefone; o teste de texto acima não valida reconhecimento real da palavra de chamada.

## Expressão facial e escuta direta temporária — Preview 0.1.46
- A face agora recebe uma expressão explícita a cada ciclo: pensando, falando, emoção de curta duração, ouvindo ou animação de espera. Uma expressão antiga não fica na tela por falta de uma atribuição posterior.
- A reação emocional tem prioridade sobre a animação de fala durante os 10 segundos, então um olho cutucado continua vermelho enquanto Nilo reclama.
- O modo manual “Falar” dura oito segundos após o microfone ficar pronto; sem fala reconhecida, retorna à escuta contínua que exige a palavra “Nilo”.
- Humor diário “Bravo” continua na barra de 24 horas, mas não prende os olhos na expressão vermelha. Depois que a reação temporária acaba, confirmar que a face retorna ao estado “Escutando”.
- Instalar o APK `previewFaceReset` como pacote separado (`br.com.iarobot.previewfacereset`); ele mantém intactos o pacote estável e os outros Previews, com memória/modelo próprios.

## Dois modos e indicador circular — Preview 0.1.48–0.1.49
- CI #73 passou nos testes unitários e montou os APKs Release e Preview, inclusive `previewModes`.
- Instalado `br.com.iarobot.previewmodes` no Moto G06 por ADB sem remover os Previews anteriores. A atualização de `previewFaceReset` falhou por assinatura diferente, então seus dados foram preservados.
- O donut pequeno apareceu no canto superior esquerdo. Toque nele abriu um modal com emoção, humor de 24 horas, incômodos, sono, escuta e disponibilidade do sensor de proximidade.
- ADB identificou acelerômetro, luz e proximidade (`sip3510_ps`). Este último detecta aproximação muito perto do telefone, não presença no cômodo.
- Troca IA → Tamagotchi ocultou Falar, Texto, Parar e Modelo; `RECORD_AUDIO` deixou de estar em execução. Troca Tamagotchi → IA restaurou os controles e `RECORD_AUDIO` voltou a executar.
- Com a câmera e a escuta ativas durante a vigília temporária, o aparelho voltou automaticamente ao sono noturno. `appops` deixou de mostrar CAMERA e RECORD_AUDIO em execução; a tela mostrou os olhos fechados e centrados, sem acompanhamento de rosto.
- O Preview 0.1.49 impede tom e mensagens de vigília ao trocar de modo durante o sono, e evita carregar GGUF enquanto dorme. A verificação de duas chamadas acústicas seguidas ainda está pendente.

## Retomada da escuta após interrupção da fala — Preview 0.1.51
- A fala local agora trata os callbacks de conclusão, erro e interrupção do Android TTS. Cada resposta recebe um identificador próprio para que um callback atrasado não reative a escuta no meio de outra fala.
- Confirmar no Moto G06 que uma fala interrompida manualmente e uma fala substituída por outra liberam o Vosk e permitem a chamada seguinte.
- Compilação e teste acústico da chamada aguardam validação deste Preview.

## Diagnóstico do caminho de áudio — Preview 0.1.52
- O modal Dados compara a flag de captura do serviço com as sessões de gravação que o Android reporta, indica silenciamento pelo sistema e informa a idade da última hipótese parcial e final.
- Esses dados são mantidos apenas na Activity durante a sessão; nenhum áudio é armazenado.
- Usar esse quadro para separar captura ausente/silenciada de fala não reconhecida.
- No Moto G06, uma leitura anterior mostrou Vosk pronto, captura ativa e uma gravação `VOICE_RECOGNITION` não silenciada; como ninguém falou naquele momento, hipótese parcial e frase completa permaneceram vazias. Isso confirma a sessão aberta, mas não que a voz chegou ao reconhecedor.
- Na inspeção seguinte, às 01:52 locais, a tela mostrou `Dormindo`; o AppOps registrou que a sessão `RECORD_AUDIO` havia terminado cerca de seis minutos antes. Não usar esse estado para avaliar a chamada: acordar pelo botão **Falar**, pela luz ou pelo acelerômetro antes do teste acústico.

## Captura recuperável e medidor de sinal — Preview 0.1.53
- A captura usa `AudioRecord` diretamente para reconhecer leituras negativas/sem amostras, encaminhar o erro ao serviço e permitir recuperação com espera progressiva, sem depender de uma exceção não tratada no leitor do SDK.
- Um watchdog confere o avanço da leitura a cada cinco segundos e reinicia uma sessão sem progresso por oito segundos; a espera progressiva só volta ao início depois de 30 segundos estáveis.
- **Dados** mostra a idade da última leitura e o nível RMS aproximado. Apenas horário e nível ficam em memória; o buffer PCM não é salvo nem enviado.
- Validar no Moto: silêncio contínuo por 10 minutos sem reinícios, nível que muda ao falar, chamada acústica, erro real do microfone seguido de retomada e liberação da captura durante sono.
- Repetir benchmark e conferir consumo de CPU/temperatura após 15 minutos; a inferência Vosk continua usando buffers PCM de 200 ms.

## Proximidade no Tamagotchi — Preview 0.1.57
- O APK usa o pacote separado `br.com.iarobot.preview157` porque o Preview anterior foi assinado por outra chave; instalar lado a lado preserva todos os dados existentes. Este pacote inicia sem GGUF importado e com suas próprias preferências.
- O Moto G06 anuncia o sensor `sip3510_ps`; o app só o registra quando a Activity está visível, o modo Tamagotchi está ativo e Nilo está acordado.
- Manter o sensor coberto por 650 ms em luz acima de 2 lux deve produzir um tom e reação carinhosa; afastar e repetir antes de 15 segundos não deve gerar outra reação. Luz baixa, sono, modo IA e saída da tela devem cancelar o gesto.
- O diagnóstico de voz do Preview 0.1.56 no aparelho mostrou Vosk pronto, `AudioRecord` ativo e não silenciado pelo Android, leitura recente, mas RMS 0% e nenhuma hipótese enquanto não havia fala humana presente. Uma frase sintética emitida pelo computador também não formou hipótese; sem confirmar que o alto-falante do computador estava sendo captado pelo telefone, esse ensaio não determina a precisão do Vosk.
- Repetir com alguém falando a 20–30 cm do Moto: abrir **Dados** depois da fala. RMS acima de 0 confirma sinal chegando ao app; hipótese parcial/final confirma reconhecimento. Se o nível continuar em 0%, verificar a rota física, o controle global de privacidade do microfone e o microfone selecionado no Android antes de mudar limiares de reconhecimento.

### Instalação e validação de fluxo — Moto G06, 2026-12-10
- GitHub Actions run [48556001694](https://github.com/wfuzatto/ia_robot/actions/runs/48556001694) passou nos testes unitários e montou Release e todas as variantes Preview.
- APK instalado como `br.com.iarobot.preview157`, versão `0.1.57-preview-0.1.57`. O Preview 0.1.56 (`br.com.iarobot.previewmodesvoice`) e os demais pacotes continuaram instalados.
- A Activity abriu em **Escutando**, `RECORD_AUDIO` ficou ativo no AppOps e a câmera permaneceu inativa.
- IA → Tamagotchi liberou `RECORD_AUDIO`; o modal mostrou o sensor de proximidade disponível e o gesto ativo, confirmando que o listener foi registrado. Tamagotchi → IA restaurou a captura. Não houve interação física de mão com o sensor.
- Com dois Previews abertos, Android manteve duas gravações `VOICE_RECOGNITION` e alternou qual delas estava silenciada. `am force-stop br.com.iarobot.previewmodesvoice` parou só o serviço antigo, sem desinstalar o pacote ou apagar seus dados; depois disso, só `br.com.iarobot.preview157` gravava e o Android reportava `silenced:false`.
- Benchmark Release no Qwen3-0.6B Q4_K_M: 29 tokens, TTFT 2,586 s, total 4,932 s e 11,94 tokens/s. Após o benchmark, PSS de 941 MB, RAM livre em torno de 1,3 GB, câmera inativa, bateria a 28 °C; a leitura térmica separada reportou SoC a 41,5 °C e estado térmico 0.
- A chamada com voz humana ainda não foi validada nesta instalação. O teste sintético do PC deixou o RMS em 0% e não verifica a rota acústica até o telefone.

## Memória direta e Preview 0.1.59 — Moto G06, 2026-12-10
- GitHub Actions run [48572942465](https://github.com/wfuzatto/ia_robot/actions/runs/48572942465) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e nas sete variantes Preview. Artefato `16417468891`.
- Instalado como `br.com.iarobot.preview159`, versão `0.1.59-preview-0.1.59`. O Preview 0.1.58 foi parado com `am force-stop`, sem desinstalar e sem apagar seus dados; os demais pacotes foram preservados.
- O GGUF Qwen3-0.6B Q4_K_M (462 MB) foi importado e carregado. Uma fala digitada de 16 tokens levou 3.023 ms até o primeiro token e 4.283 ms no total, a 11,90 tokens/s.
- Nilo guardou “Ana”, “Santos” e “samba”; ao perguntar “Qual cidade eu moro?”, respondeu “Você me contou que mora em Santos.” com o estado “Lembrei de você · memória local”, sem geração do GGUF. A tela **Ver o que aprendi** exibiu os três fatos.
- O histórico e os fatos sintéticos foram apagados; a tela confirmou que não há fatos nem bordões. O GGUF ficou carregado.
- A gravação `VOICE_RECOGNITION` do `.preview159` ficou ativa e `silenced:false`; a tela voltou a **Escutando**. Ainda não houve fala humana para validar RMS, transcrição parcial/final ou resposta acústica. Não considerar a chamada por voz aprovada até esse teste.

## Pico de sinal e decodificação Vosk — Preview 0.1.60
- O diagnóstico **Dados** mantém por 5 segundos o maior nível RMS visto, junto com o nível instantâneo. Guarda só cinco amostras pequenas de nível/horário; não grava nem guarda áudio.
- Extraí o mesmo modelo português do APK 0.1.59 e testei localmente com voz SAPI pt-BR a 16 kHz: “Ei, Nilo, me faz rir” foi decodificado como “nilo me faz rir” (o prefixo “Ei” caiu), forma que o roteador já aceita. A frase sem o nome do robô continua sendo descartada.
- Reproduzir a amostra sintética nos alto-falantes do PC enquanto o Moto escutava gerou transcrições incorretas (“ano novo”, “leiam”/“mim”) e não uma resposta. O RMS já estava em 0% quando os dados foram consultados; a posição do telefone e a qualidade da rota PC → microfone não foram medidas.
- O Preview 0.1.60 também cobre por teste unitário a janela de pico de cinco segundos e a rota da transcrição “nilo me faz rir”. Ainda falta uma pessoa dizer a chamada perto do Moto G06 para confirmar reconhecimento e resposta no uso real.

### CI e instalação no Moto G06 — Preview 0.1.60 — 2026-12-10
- GitHub Actions run [48581320769](https://github.com/wfuzatto/ia_robot/actions/runs/48581320769) passou em testes unitários, Release e nas variantes Preview. Artefato `16422127336`.
- Instalado como `br.com.iarobot.preview160`, versão `0.1.60-preview-0.1.60`, ao lado do `.preview159` (forçado a parar sem apagar dados). O GGUF de 462 MB foi importado e, após encerrar e reabrir o processo, carregou automaticamente; PSS observado em cerca de 980 MB.
- A sessão de voz do `.preview160` permaneceu ativa e `silenced:false`. Na reprodução seguinte pelo PC, **Dados** mostrou nível atual 0%, pico de 5 s 0% e nenhuma hipótese; essa fonte não levou som ao microfone nessa tentativa. Não é validação acústica humana.

## Medidor acústico e escuta manual — Preview 0.1.61
- O nível agora agrega os blocos de áudio de cada segundo inteiro; o painel preserva duas casas decimais, em vez de arredondar qualquer sinal abaixo de 1% para zero. A janela **Falar** passa a aceitar uma frase direta por até 15 segundos depois que a captura estiver pronta.
- O medidor mantém somente soma dos quadrados, contagem de amostras e nível por segundo; nenhum áudio PCM é salvo ou mantido entre janelas de cálculo. O pico diagnóstico continua restrito aos cinco segundos recentes.
- Esta alteração torna o sinal baixo/curto mais visível, mas ainda é necessário dizer “Ei, Nilo, me faz rir” perto do Moto G06, confirmar uma hipótese parcial/final e ouvir a resposta. Estado de captura não valida esse teste.

### CI e instalação no Moto G06 — Preview 0.1.61 — 2026-12-10
- GitHub Actions [run 48587092379](https://github.com/wfuzatto/ia_robot/actions/runs/48587092379) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e todas as variantes Preview. Artefato `16424432272`.
- Instalado como `br.com.iarobot.preview161`, versão `0.1.61-preview-0.1.61`. O Preview 0.1.60 foi parado sem desinstalar nem apagar seu GGUF ou dados; a instalação inicial do `.preview161` estava sem GGUF.
- O GGUF `Qwen3-0.6B-Q4_K_M.gguf` (462 MB), já presente em Downloads do Moto, foi importado no `.preview161`. Após `am force-stop` e nova abertura, o modelo carregou automaticamente; PSS de 980 MB.
- Vosk ficou pronto e `RECORD_AUDIO` permaneceu ativo; **Falar** abriu a janela manual de 15 s e expirou de volta ao standby mantendo a escuta.
- **Dados** indicou nível ambiente de 0,04%, pico de 5 s de 0,04% e nenhuma hipótese enquanto não havia fala humana. A reprodução sintética no PC não alterou o nível nem gerou hipótese, portanto não validou a rota acústica.
- O usuário havia reportado que um Preview anterior não respondeu às chamadas. Na verificação do `.preview161` ainda falta uma chamada humana próxima ao Moto para confirmar nível durante a fala, hipótese parcial/final e resposta.

### Preview 0.1.62 — memória do diário e Moto G06
- A recuperação de histórias pesquisa as 1.000 conversas mantidas; compara termos sem distinguir acentos e ordena relevância antes da recência. Testes unitários cobrem uma lembrança no índice 900 e “avó”/“avo”. Isso consulta o diário local; não treina os pesos da LLM.
- GitHub Actions [run 48597662652](https://github.com/wfuzatto/ia_robot/actions/runs/48597662652) passou em testes unitários, Release e todas as variantes Preview. Artefato `16429869979`.
- Instalado no Moto G06 como `br.com.iarobot.preview162`, versão `0.1.62-preview-0.1.62`. O `.preview161` foi parado sem desinstalar nem apagar seus dados. O GGUF Qwen3-0.6B Q4_K_M foi importado e carregou automaticamente nesta instalação.
- Em **Dados**, Vosk aparece pronto, captura do serviço ativa, Android reporta `VOICE_RECOGNITION`, leitura recente de 0,04% e pico de 0,04%; não havia hipótese parcial/final. O diagnóstico do Android mostrou a sessão do `.preview162` ativa e `silenced:false` por cerca de oito minutos, sem ciclo de abre/fecha nesse intervalo.
- Cancelei uma edição de texto de teste antes de enviar; ela não entrou no diário. A tela voltou a **Escutando**.
- A chamada acústica feita por uma pessoa continua pendente. Captura aberta e RMS de ambiente não comprovam reconhecimento: falar “Ei, Nilo, me faz rir” perto do Moto e conferir hipótese parcial/final e resposta.

### Preview 0.1.63 — lembranças e escuta no Moto G06
- Perguntas pessoais com pelo menos dois termos relevantes agora citam a fala original encontrada no diário, sem pedir que o Qwen pequeno reconstrua o detalhe. Perguntas anteriores são excluídas da busca como fonte para evitar eco. Testes cobrem uma lembrança no índice 900 de 1.000 e uma pergunta mais recente com os mesmos termos.
- GitHub Actions [run 48603423306](https://github.com/wfuzatto/ia_robot/actions/runs/48603423306) passou em testes unitários, Release e todas as variantes Preview. Artefato `16433706083`.
- Instalado como `br.com.iarobot.preview163`, versão `0.1.63-preview-0.1.63` (versionCode 64). APK PreviewModesVoice SHA-256: `CD01C26145B22122263A55B9B3780B71AE6E1255C354744554F28F57BA7E9CE9`.
- O `.preview162` foi parado sem desinstalar; seu GGUF e demais arquivos foram preservados. O `.preview163` é uma instalação paralela nova e não precisou do GGUF para o ensaio de memória.
- Ensaio local sintético: após guardar “Quando eu era crianca minha avo me ensinou fazer pao de queijo em Campinas”, perguntei “O que minha avo me ensinou a fazer em Campinas”. O Nilo respondeu “Achei no nosso diário: ‘Quando eu era crianca minha avo me ensinou fazer pao de queijo em Campinas’.” A resposta saiu da memória local sem inferência.
- Apaguei as conversas sintéticas; **Ver o que aprendi** confirmou que não restaram fatos, bordões nem conversas.
- O app abriu em **Escutando**; Android reportou uma única sessão `VOICE_RECOGNITION` do `.preview163` com `silenced:false`. **Falar** mostrou “Fale agora” e, sem fala, voltou a **Escutando** após 15 s. A chamada acústica humana segue pendente; captura e entrada de texto não comprovam reconhecimento de voz.

### Preview 0.1.64 — descarte de fala sem chamada — 2026-12-10
- A tela principal só mostra transcrição parcial durante **Falar** ou depois que o Vosk reconhece uma chamada; hipóteses sem chamada continuam em **Dados**. Uma frase final sem chamada deixa a tela em **Escutando** e preserva a resposta anterior, sem iniciar inferência.
- GitHub Actions [run 48611850657](https://github.com/wfuzatto/ia_robot/actions/runs/48611850657) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e todas as variantes Preview. Artefato `16436018073`.
- A revisão documental deste registro também passou em GitHub Actions [run 48615059864](https://github.com/wfuzatto/ia_robot/actions/runs/48615059864); artefato `16439241352`.
- Instalado no Moto G06 como `br.com.iarobot.preview164`, versão `0.1.64-preview-0.1.64` (versionCode 65), ao lado do `.preview163`; o pacote anterior foi parado sem desinstalar nem apagar seus dados.
- O GGUF `Qwen3-0.6B-Q4_K_M.gguf` (462 MB) foi importado de Downloads. PSS do processo após a importação: 998 MB. No teste local por texto “gravidade”, respondeu “Não lembro.” em 5 tokens, TTFT 2.667 ms e total 3.062 ms (10,13 tokens/s). A medição anterior de 11,16 tokens/s pertence ao `.preview163`.
- Diagnóstico do `.preview164`: modelo Vosk pronto, captura do serviço ativa, Android reportou `VOICE_RECOGNITION` não silenciado e RMS ambiente de 0,06%. Após 30 s sem fala, não havia hipótese parcial/final e a tela seguia em **Escutando**.
- Após a resposta falada do teste, os diagnósticos continuaram sem hipótese parcial/final; RMS 0,04% e captura ainda ativa. Apaguei a conversa sintética; **Ver o que aprendi** confirmou que não restaram fatos nem bordões. **Falar** expirou em 15 s e voltou a **Escutando**.
- Em leitura posterior no Moto, o diagnóstico registrou RMS 0,65%, pico 4,52%, hipótese parcial “o” (88 s) e frase final “ma” (5 s); a tela permaneceu em **Escutando** e conservou “Não lembro.”. O final sem chamada não acionou resposta, confirmando que esse áudio é filtrado sem iniciar inferência.
- A mesma sessão Android `VOICE_RECOGNITION` do `.preview164` (`session 17873`, `silenced:false`) continuava ativa na leitura posterior; não houve reinício periódico observado.
- A fala sem chamada foi exercitada no aparelho. A chamada humana ainda precisa confirmar que “Ei, Nilo, me faz rir” gera transcrição e resposta.

### Preview 0.1.65 — tolerância limitada a erro no nome — 2026-12-10
- Para o robô chamado Nilo, pedidos explícitos de piada são recuperados se o Vosk transcrever o nome como “Nino” ou “Milo”, inclusive com “Ei” antes do nome. A recuperação continua limitada a frases de piada conhecidas; outros pedidos precisam do nome configurado e fala sem chamada segue descartada.
- Testes unitários cobrem as duas confusões, o prefixo “Ei”, nomes diferentes, pedidos não listados e fala sem palavra de chamada.
- A variante `previewModesVoice` agora instala como `br.com.iarobot.preview165` (versionCode 66), preservando o `.preview164` e seus dados para comparação no Moto G06.
- GitHub Actions [run 48626302051](https://github.com/wfuzatto/ia_robot/actions/runs/48626302051) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e nas variantes Preview. Artefato `16446171499`.
- O APK Preview, baseado no build type Release, foi instalado no Moto G06 como `0.1.65-preview-0.1.65`; SHA-256 `298F4966D0338301F14BFFB0B67115523713064C81AE812589E9BB5D71D4DF31`.
- Capture Vosk `VOICE_RECOGNITION` mono a 16 kHz: a sessão `17905` permaneceu ativa e `silenced:false` de 16:26:53 até o encerramento explícito do app às 16:40:50 para testar o carregamento automático; não houve reinício periódico observado nesse intervalo. Reabrir o app iniciou a sessão `17953`, também ativa e `silenced:false`.
- Importei `Qwen3-0.6B-Q4_K_M.gguf` (484.220.320 bytes; 461 MiB pelo painel **Dados**) de Downloads. Após `am force-stop` e nova abertura, o modelo foi recarregado automaticamente; o benchmark executou novamente. PSS observado: 973.669 KiB; RAM disponível: 1.341 MB.
- Benchmark inicial: 11 tokens, TTFT 2.967 ms, total 3.849 ms, 11,34 tokens/s. Após reabrir o app: 11 tokens, TTFT 3.744 ms, total 4.669 ms, 10,81 tokens/s. A câmera não estava autorizada nem em uso durante esses ensaios.
- O painel **Dados** mostrou Vosk pronto e captura ativa, mas RMS ambiente de 0,04%, pico de 0,05% e nenhuma hipótese parcial/final. Isso não valida reconhecimento falado; a chamada humana ainda precisa confirmar que “Ei, Nilo, me faz rir” produz transcrição e resposta.

### Preview 0.1.66 — retorno ao standby após resposta — 2026-12-10
- O diagnóstico do `.preview165` no Moto G06 confirmou uma única captura `VOICE_RECOGNITION`, ativa e `silenced:false`; o painel **Dados** mostrou RMS ambiente de 0,04%, pico de 0,05% e nenhuma hipótese parcial/final durante a inspeção. A sessão do microfone continuava aberta, mas não havia fala humana para testar nessa leitura.
- Corrigido o rótulo que permanecia nos números do benchmark depois de uma resposta: o fim da fala agora restaura “Escutando” ou o estado apropriado (janela de **Falar**, Tamagotchi ou sono). Sem voz TTS local, a resposta em texto continua visível e o status retorna ao standby após dois segundos.
- Uma frase reconhecida sem chamada mostra por 1,8 s “Frase sem chamada”, depois volta ao standby; ela continua sem acionar resposta ou inferência. O aviso “Tô aqui. Manda a boa.” da janela de **Falar** agora usa o texto correto em TTS.
- Testes unitários novos verificam o retorno a **Escutando**, a preservação da janela manual e a prioridade de sono/Tamagotchi.
- GitHub Actions [run 48635593887](https://github.com/wfuzatto/ia_robot/actions/runs/48635593887) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e todas as variantes Preview. Artefato `16451420664`.
- Instalado como `br.com.iarobot.preview166`, versão `0.1.66-preview-0.1.66` (versionCode 67), ao lado dos Previews anteriores. O `.preview165` foi parado com `am force-stop`, sem desinstalar nem apagar seu modelo/dados. APK PreviewModesVoice SHA-256: `429792DFD59A2AF93BF587ED14A54F164F4C630D3EC84DF426A6C0B26686C7E4`.
- Importe o `Qwen3-0.6B-Q4_K_M.gguf` de 484.220.320 bytes de Downloads para o `.preview166`. Após `am force-stop` e reabertura, o modelo carregou automaticamente: painel **Dados** mostrou 461 MB; PSS de 973.552 KiB após reiniciar e 993.501 KiB após o benchmark, com 1.237 MB de RAM disponível na leitura anterior.
- Benchmark local do GGUF: 31 tokens, TTFT 2.979 ms, total 5.483 ms, 11,98 tokens/s. A resposta local por texto “me faz rir” produziu uma piada sem esperar o GGUF; depois da fala TTS e do benchmark, a interface voltou a “Escutando”. Apaguei as conversas sintéticas; **Ver o que aprendi** confirmou que não restaram fatos nem bordões.
- Depois do reinício do processo, o Android registrou a sessão `18025` como `VOICE_RECOGNITION`, mono/16 kHz, `silenced:false`; o painel mostrou Vosk pronto e captura ativa. Ainda falta uma pessoa dizer “Ei, Nilo, me faz rir” perto do Moto para validar transcrição e resposta acústicas.

### Preview 0.1.67 — fila durante carga e recuperação de TTS — 2026-12-10

- Pedido geral reconhecido enquanto o GGUF carrega automaticamente agora fica guardado e é enviado ao modelo assim que a carga termina; respostas instantâneas de brincadeira continuam imediatas.
- A escuta volta a aceitar resultados se o mecanismo TTS não entregar callback de fim; o watchdog interrompe a fala travada depois de um prazo proporcional ao texto. O botão **Falar** inicia seu limite de 15 segundos mesmo quando a captura já está ativa.
- No Moto, antes da atualização, o painel **Dados** mostrou serviço/captura ativos e leitura recente, mas nenhuma transcrição parcial ou final desde a abertura atual do app. O RMS de 0,04% foi medido em silêncio ambiente e não valida a entrada durante fala humana.
- GitHub Actions [run 48643925079](https://github.com/wfuzatto/ia_robot/actions/runs/48643925079) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e todas as variantes Preview. Artefato `16455935648`.
- Instalado como `br.com.iarobot.preview167`, versão `0.1.67-preview-0.1.67` (versionCode 68). O `.preview166` foi parado com `am force-stop`, sem desinstalar nem apagar o GGUF/histórico. APK PreviewModesVoice SHA-256: `620A2C1614B9086D5FAE87BE4303E976D4C620A7D4A9F11BD2E22597E9058C35`.
- O GGUF Qwen3-0.6B Q4_K_M de 484.220.320 bytes foi importado de Downloads no `.preview167`; o painel mostrou 461 MB. Depois de reiniciar o processo, o app voltou a **Escutando**. O diagnóstico confirmou Vosk pronto, captura ativa e TTS local disponível; memória livre observada: 1.166 MB.
- Teste por texto de “me faz rir” exibiu a resposta offline e voltou a **Escutando**. O histórico sintético desse teste foi apagado.
- O usuário reportou que duas chamadas faladas não responderam; o teste acústico no 0.1.67 está pendente. O ADB confirma a permissão de microfone e a sessão ativa, mas não consegue gerar fala humana para validar a transcrição.

### Preview 0.1.68 — estado de microfone silenciado — 2026-12-10

- O serviço agora registra `AudioManager.AudioRecordingCallback` e correlaciona `AudioRecordingConfiguration.isClientSilenced` com o ID exato da sessão `AudioRecord` usada pelo Vosk. A tela e a notificação deixam de afirmar que está escutando se o Android estiver silenciando a captura e voltam ao standby quando ela for liberada.
- A detecção observa as mudanças do sistema sem reiniciar o gravador em ciclos curtos; o watchdog de falha da captura continua separado para quando as leituras realmente pararem.
- O teste unitário de `VoiceStandbyStatus` confirma que o estado silenciado é mostrado. GitHub Actions [run 48650451378](https://github.com/wfuzatto/ia_robot/actions/runs/48650451378) passou em testes unitários, Release e todas as variantes Preview.
- Preview APK separado: `br.com.iarobot.preview168`, versionCode 69, em `outputs/ia-robot-preview-0.1.68/IA-Robot-v0.1.68-preview.apk`; SHA-256 `5A63935B3EBE4E379DD5FD69815B36E779646F183430471D5EEA033A2335865A`.
- APK instalado no Moto como `br.com.iarobot.preview168`, versionCode 69. Não abri o app nem iniciei seu serviço de microfone. O `.preview167` continua com a sessão `18089` ativa, `silenced:false`, `RECORD_AUDIO` permitido e serviço em primeiro plano; assim a instalação paralela preserva o teste acústico pendente no `.preview167`.
- A transição entre microfone silenciado e liberado não foi induzida no aparelho; o estado saudável sem silenciamento foi observado na seção seguinte. O teste de palavra de chamada, transcrição e resposta com fala humana segue pendente.
- Leitura ADB posterior no Moto com Android 15/API 35: `.preview167` mantinha uma única sessão `VOICE_RECOGNITION` ativa, `silenced:false`, com `RECORD_AUDIO` permitido e serviço em primeiro plano havia cerca de 50 minutos. O processo não foi reiniciado durante essa janela observada. Isso apoia a continuidade da captura, mas não comprova que uma chamada falada foi reconhecida ou respondida.
- O histórico anterior mostra a sessão `18057` silenciada/liberada às 18:00:54 e uma nova sessão `18089` não silenciada às 18:00:59, durante a reabertura do processo do app. Essa observação ocorreu antes do primeiro lançamento do .168 no aparelho; consulte o teste seguinte.

### Primeiro teste do Preview 0.1.68 no Moto G06 — 2026-12-10

- Moto G06, Android 15/API 35, conectado por ADB. O pacote `br.com.iarobot.preview168` foi iniciado; o Preview 0.1.67 foi parado sem desinstalação. Só o serviço de voz do .168 ficou ativo.
- O diagnóstico mostrou Vosk pronto, captura ativa e não silenciada. O Android listou uma sessão própria `VOICE_RECOGNITION` (16 kHz, mono) com `silenced:false`, e `RECORD_AUDIO` permaneceu permitido.
- Importado no .168 o `IA-Robot-Qwen3-0.6B-v0132.gguf` de Downloads; o painel mostrou 461 MB. Uma consulta curta enviada por texto recebeu resposta local: 18 tokens, TTFT 2.922 ms, total 4.419 ms e 11,36 tokens/s. A leitura após essa resposta mostrou 1.362 MB de RAM disponíveis, bateria a 28 °C e estado térmico 0. É uma amostra curta de inferência textual, não uma validação por voz.
- Após gerar a resposta, a interface voltou a **Escutando — diga Ei, Nilo** e a sessão de microfone continuou ativa. Em silêncio ambiente, o diagnóstico marcou RMS de aproximadamente 0,04% e nenhuma hipótese parcial.
- Foi emitida uma frase TTS pt-BR pelo computador, mas o nível do microfone no Moto não mudou e nenhuma transcrição apareceu. A rota acústica entre o PC e o telefone não ficou comprovada; não contar esse resultado como teste de reconhecimento.
- **Pendente:** dizer perto do Moto “Ei, Nilo, me conta uma piada curta” e conferir a frase em **Dados**, a resposta e o retorno a **Escutando**. O estado `silenced:false` prova que o Android não está bloqueando a sessão, mas sozinho não prova que a fala chega ao Vosk nem que a chamada foi reconhecida.
- Após `force-stop` e reabertura do .168, o GGUF persistido carregou sem nova importação; a consulta textual “Defina fotossintese em uma frase” recebeu resposta. O diagnóstico registrou 16 tokens, TTFT 3.575 ms, total 4.963 ms, 10,81 tokens/s, 1.302 MB livres, bateria a 29 °C e estado térmico 0. A tela voltou a **Escutando**; a nova sessão `18185` permaneceu `silenced:false`.
- Logo após essa resposta pelo TTS local, **Dados** registrou a frase “fotossíntese adiada”. Isso sugere uma hipótese Vosk atrasada do áudio do robô; a origem ainda precisa de confirmação acústica.
- A alteração enfileira `Recognizer.reset()` para a thread que lê o `AudioRecord` ao começar e terminar a fala. Os testes cobrem coalescência e transferência entre threads; a captura permanece aberta. O CI #130 passou, mas o APK não pôde substituir o .168 instalado: o Android retornou `INSTALL_FAILED_UPDATE_INCOMPATIBLE` por diferença de assinatura. A instalação falhou antes de substituir o app, então o GGUF e o histórico do .168 foram preservados.
- O CI #131 apontou que `versionCode`/`versionName` precisam ser definidos na saída da variante. A correção compilou e o CI #132 passou em `testDebugUnitTest`, `assembleRelease` e todas as variantes Preview. O artefato `ia-robot-android-apks` foi publicado no [run #132](https://github.com/wfuzatto/ia_robot/actions/runs/48669471134); SHA-256 do ZIP: `858619379ED8B7AD3D69DB374FF036CA751525F7CC7A1725D3ED9CC8CEC7EE36`.
- O APK isolado `br.com.iarobot.preview169` (versionCode 70, versionName `0.1.69-preview`, SHA-256 `19CC4F8E8205C70E9053D0272443F0AAE63BB8EC517290F6744AFD031FAD7698`) instalou com sucesso. O app recebeu `RECORD_AUDIO`, abriu o serviço em primeiro plano e exibiu **Escutando — diga Ei, Nilo**. O Android registrou uma única sessão `VOICE_RECOGNITION` `18217`, mono 16 kHz, `silenced:false`; após pelo menos 30 segundos, a sessão permanecia sem evento de reinício e não havia falha fatal no logcat.
- O teste local pelo botão **Texto** com “Ei Nilo me faz rir” gerou uma piada programada sem GGUF e voltou a **Escutando** após o TTS. No diagnóstico seguinte, a última hipótese parcial e a última frase reconhecida continuavam vazias; a sessão `18217` permaneceu ativa. Isso confirma o fluxo de resposta programada e retorno visual ao standby, mas não prova que o microfone recebeu o TTS nem que a chamada falada foi reconhecida.
- Com a captura já ativa, tocar em **Falar** mostrou **Fale agora**; sem entrada de fala, o prazo de 15 segundos terminou e a tela voltou a **Escutando**, mantendo a mesma sessão `18217` sem novo evento de gravação.
- Continuação no Moto G06: o GGUF `Qwen_Qwen3-0.6B-Q4_K_M.gguf` foi selecionado de Downloads no .169 e carregou automaticamente; o diagnóstico mostrou modelo de 461 MB, Vosk pronto, captura ativa e `silenced:false`. O benchmark local mediu 25 tokens, TTFT de 3.790 ms, total de 6.096 ms e 10,41 tokens/s; RAM disponível 1.251–1.321 MB, bateria 28 °C e estado térmico 0.
- Para testar a entrada sem uma pessoa disponível, reproduzi pelo alto-falante do computador a frase “Ei Nilo, me faz rir” enquanto **Falar** estava armado. O diagnóstico não recebeu uma nova frase final: continuou mostrando “sou” de uma leitura anterior; RMS ficou perto de 0,04% e pico de 0,07%. A tela também exibiu “Não lembro.” com 5 tokens (7,92 tokens/s), mas o diagnóstico não associou esse texto a uma transcrição nova, então não conto isso como resposta à frase reproduzida. O teste sintético não demonstra que o som chegou ao microfone do telefone nem valida reconhecimento humano. O caminho por voz segue pendente; a captura está aberta, mas ainda não temos evidência de que a fala está chegando ao Vosk.
- Verificação adicional: `AudioFlinger` ainda mostrava a sessão `18217` ativa às 20:56, iniciada às 20:16, com entrada `AUDIO_DEVICE_IN_BUILTIN_MIC`, `VOICE_RECOGNITION`, 16 kHz e sem silenciamento; a permissão `RECORD_AUDIO` estava concedida. Isso confirma continuidade e rota para o microfone integrado, mas não o nível da fala humana.
- Os WAVs sintéticos Maria pt-BR mono/16 kHz foram decodificados localmente pelo modelo português do Vosk via Python 0.3.45: `maria_wake.wav` → `nilo`; `maria_full.wav` e `maria_name.wav` → `nilo me faz rir`; `maria_joke.wav` → `conta uma piada curta`. O teste unitário do app já cobre o roteamento de `nilo me faz rir` para uma piada imediata. Isso valida áudio limpo + modelo + regra isoladamente, não a entrada acústica no Android nem o Vosk Android 0.3.75.
- Reproduzi `maria_full_normalized.wav` (pico PCM 30.000; RMS 2.721) pelo alto-falante do PC enquanto **Falar** estava armado. No diagnóstico do Moto, a frase final nova foi `endro`, não `nilo me faz rir`, e o app não acionou a piada. A leitura confirma que algum áudio virou uma hipótese no fluxo do Android, mas não que a chamada foi reconhecida. A repetição do mesmo WAV pelo Vosk Python reconhece `nilo me faz rir`.
- O .168 continua instalado, mas foi parado durante a verificação do .169 para evitar dois clientes de microfone; seus dados não foram removidos. O .169 tem armazenamento próprio e começa sem o GGUF importado no .168, então nesta instalação ficam disponíveis as respostas programadas sem o modelo.
- **Pendente:** validar com fala humana “Ei, Nilo, me faz rir”, conferir a transcrição e a resposta, e observar o retorno ao standby após o TTS. A sessão `silenced:false` e a estabilidade em silêncio não provam o reconhecimento de fala nem a correção do eco.

### Preview 0.1.70 — captura e desempenho no Moto G06 — 2026-12-10
- O GitHub Actions [run 48680393671](https://github.com/wfuzatto/ia_robot/actions/runs/48680393671) passou em `:app:testDebugUnitTest`, `:app:assembleRelease` e todas as variantes Preview. Artefato `16471488186`; SHA-256 do ZIP `75e7ecc6811b035bf56c875a92dd3dceff1416b2d46526d11e0e4cf1250b0804`. O APK `.preview170` extraído tem 72.521.321 bytes e SHA-256 `848b95d2dab6d0e7ce8a6e839fe3589d023416fd769b4791fa73d9428a343011`.
- Instalado como `br.com.iarobot.preview170`, versão `0.1.70-preview` (versionCode 71), ao lado do `.preview169`; parei o .169 sem desinstalar nem apagar dados. Concedi `RECORD_AUDIO` e notificações. O GGUF `Qwen_Qwen3-0.6B-Q4_K_M.gguf` foi selecionado em Downloads e carregou automaticamente; o app informa 461 MB.
- **Dados** mostrou Vosk pronto, captura ativa, microfone não silenciado, `VOICE_RECOGNITION` em 16 kHz e entrada `AUDIO_DEVICE_IN_BUILTIN_MIC`. O AudioFlinger registrou uma sessão `.preview170` (`18313`) ativa na leitura. A mesma tela informa **AGC do microfone: indisponível neste aparelho**; a tentativa de usar AGC do Android não foi efetiva neste Moto.
- Benchmark no próprio Moto: 19 tokens, TTFT 2.943 ms, total 4.471 ms e 11,78 tokens/s; RAM disponível 1.326 MB, bateria 28 °C e estado térmico 0.
- Reproduzi `maria_full_normalized.wav` no computador, mas o RMS e a transcrição no Moto não mudaram. A saída padrão do Windows está em `Alto-falantes (2- JBL Tour Pro 3)`; portanto, não há evidência de que esse áudio tenha chegado ao telefone. Também tentei abrir a cópia local do WAV no Android, mas o sistema não tem atividade registrada para `audio/wav`; não conto esses ensaios como reconhecimento.
- **Pendente:** com o .170 aberto em **Escutando**, falar perto do Moto “Ei, Nilo, me faz rir” e conferir em **Dados** a hipótese parcial/final, a resposta e o retorno ao standby. O microfone permanece aberto, mas o teste deste turno não comprovou que a fala humana chega ao Vosk nem que o AGC de software/hardware corrige o nível.

### Preview 0.1.71 — ganho digital adaptativo — 2026-12-10
- O GitHub Actions [run 48686125802](https://github.com/wfuzatto/ia_robot/actions/runs/48686125802) passou em testes unitários, Release e todas as variantes Preview. Artefatos: `16474642996` (conjunto completo) e `16474985950` (APK separado de 49 MB). SHA-256 do ZIP separado: `9fff6db631fcb902ff3241ca88752906db06452c6c0151b42997d725d72f924f`; APK extraído com 72.521.325 bytes, SHA-256 `f5413a6627f7bacb6a03a937b5e348cec1c1ac86644f8e25a4f44fae0399e2dd`.
- Instalado como `br.com.iarobot.preview171`, versão `0.1.71-preview` (versionCode 72). Parei o `.preview170`, sem desinstalar nem apagar seus dados. Concedi microfone e notificações, acordei o Nilo pelo botão **Falar** e importei novamente o GGUF Qwen3-0.6B Q4_K_M; o painel mostrou 461 MB. PSS após carga: 994.002 KiB.
- O painel **Dados** confirmou Vosk pronto, captura ativa, microfone não silenciado e sessão `VOICE_RECOGNITION` 16 kHz pelo microfone integrado (`session 18345`). O AGC Android continua indisponível; o ganho digital adaptativo aparece ativo e mostra o fator atual e o pico de cinco segundos. Na leitura após a saudação de despertar, registrou nível bruto de 0,04%, pico bruto de 0,06% e pico de ganho de 7,7×; não havia hipótese parcial/final. Não houve fala humana, então isso não valida a sensibilidade nem a precisão da chamada.
- Benchmark no Moto: 29 tokens, TTFT 3.114 ms, total 5.354 ms, 12,50 tokens/s; RAM disponível 1.518 MB antes do benchmark, bateria 27 °C e estado térmico 0. A captura permaneceu ativa após importar o modelo; quando expirou a janela de despertar noturno de cinco minutos, a interface voltou a **Dormindo** e a sessão foi liberada, conforme o ciclo de sono configurado.
- **Pendente:** acordar o aparelho e dizer perto do microfone “Ei, Nilo, me faz rir”; conferir hipótese parcial/final, resposta, fator de ganho e retorno a **Escutando**. A rota acústica continua sem validação humana.

### Confirmação da palavra de chamada
- No teste manual seguinte, o usuário informou que duas chamadas no modo IA não produziram resposta. Sem as leituras de **Dados**, não dá para separar falha de captação/transcrição de falha no tratamento da chamada.
- Correção: ao reconhecer apenas “Ei, Nilo”, o app toca um sinal curto em vez de falar por TTS, mantendo o microfone/Vosk ativo para receber o pedido que venha em seguida.
- O GitHub Actions [run 48691487134](https://github.com/wfuzatto/ia_robot/actions/runs/48691487134) passou. O artefato [Preview 0.1.71](https://github.com/wfuzatto/ia_robot/actions/runs/48691487134) está disponível como `ia-robot-preview-0.1.71`, ID `16477376521`; SHA-256 do ZIP: `60bf70aa1bb9a4a8737f82abf10217ae0bec28bccd0fdc9ed9af2aaa6e32e5d6`.
- **Pendente:** instalar esta compilação no Moto G06 e repetir a chamada, observando no painel **Dados** a hipótese parcial/final e o nível bruto do microfone.

### Preview 0.1.72 — validação da chamada em pacote separado
- O GitHub Actions [run 48693482028](https://github.com/wfuzatto/ia_robot/actions/runs/48693482028) passou em `:app:testDebugUnitTest`, Release e todas as variantes Preview. Artefato `ia-robot-preview-0.1.72`, ID `16477822825`; SHA-256 do ZIP `2c8fff8b4cfc439522bb2f4d71b0942b5591816ec9702bcb485039c6c72f9505`. O APK extraído tem SHA-256 `506bff37e5dac50acce5e44fe828e89e14f74143b15d05c178d132f5e520297c`.
- A tentativa de atualizar `.preview171` foi recusada por assinatura incompatível. Preservei esse pacote e seus dados; instalei `br.com.iarobot.preview172` (versionCode 73) ao lado dele, com permissões de microfone e notificações concedidas.
- Reimportado do Downloads o `Qwen_Qwen3-0.6B-Q4_K_M.gguf`: 461 MB. O app carregou automaticamente, mostrou **Escutando** e concluiu o benchmark: 38 tokens, TTFT 3.177 ms, total 6.121 ms, 12,57 tokens/s. PSS observado: 959.783 KiB; RAM disponível: 1.442 MB.
- O painel **Dados** confirmou Vosk pronto, captura ativa, microfone não silenciado e gravação reconhecida pelo Android; ganho digital máximo recente 8×. A entrada bruta ficou em 0,06% com pico de 0,08%; não houve hipótese parcial/final porque não foi feita fala humana. Após o botão **Falar**, o prazo de 15 s expirou e a interface voltou a **Escutando**.
- O GitHub Actions [run 48695512911](https://github.com/wfuzatto/ia_robot/actions/runs/48695512911) também passou. Porém, `adb install -r` da compilação desse run sobre o `.preview172` instalado retornou `INSTALL_FAILED_UPDATE_INCOMPATIBLE`; app, modelo e dados atuais permaneceram intactos. Os logs confirmam os quatro secrets de assinatura vazios, então cada runner usa uma chave debug temporária. Para atualizar o mesmo pacote em builds futuros, configure a chave estável descrita no README.
- **Pendente:** falar perto do Moto “Ei, Nilo, me faz rir” e confirmar transcrição, sinal curto de chamada e resposta audível. O teste acústico humano continua necessário.