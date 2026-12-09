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
- Repetir o teste com tela apagada e após alternar de app; confirmar que a notificação permanece, o fluxo não reinicia, uma chamada sem pedido abre a janela de 8 segundos para a frase seguinte e a resposta local aparece na notificação. Conferir também despertar por luz e acelerômetro. Em Configurações de privacidade, validar que a captura para durante sono e inferência e volta após resposta/despertar.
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
