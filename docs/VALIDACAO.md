# Protocolo de validação Moto G06

## Aceite da v0.1
- Rodar testes unitários e compilar Release; não medir velocidade usando APK Debug, pois o código nativo fica sem otimizações de produção.
- Confirmar ABI arm64 e RAM física (RAM Boost não conta).
- Instalar, iniciar sem modelo e testar olhos, toque, sono e retorno.
- Confirmar que a escuta inicia ao abrir, descarta fala sem palavra de chamada e retoma após silêncio. **Falar** aceita frase direta; **Parar** pausa. O serviço deste Moto G06 não mantém a sessão Android segmentada; avaliar Vosk/Sherpa com `AudioRecord` contínuo para remover ciclos audíveis.
- Repetir o teste com tela apagada e após alternar de app; registrar que a versão atual pausa no fundo até existir serviço de microfone em primeiro plano.
- Importar GGUF Qwen3.5-0.8B e Qwen3-0.6B separadamente; medir Release com a mesma pergunta. A versão 0.1.3 ativa KleidiAI, lote de prompt 128, 2 threads de geração, 4 de prompt, janela 512 e limite de saída 48 tokens; registrar as métricas antes/depois.
- Registrar TTFT, tokens/s, memória disponível, estado térmico e temperatura da bateria após 1, 5, 15 minutos. Temperatura da bateria não é temperatura da CPU.
- Testar cancelamento e reabertura do app; verificar erros de contexto e GGUF inválido.
- Ativar modo avião; confirmar texto, detecção facial e voz local (se instalada), sem fallback remoto.
- Testar permissões negadas, câmera ligada/desligada e funcionamento simultâneo.
- Metas experimentais: reação visual <100 ms, geração 5–10 t/s, 30 FPS ou mais. Não são medições.
- Interromper testes se houver alerta térmico do aparelho, comportamento instável ou temperatura excessiva.

## Evolução
1. Vosk português offline com pacote local verificável e wake word/VAD.
2. TTS Piper/Sherpa com fila de frases, interrupção e supressão de eco.
3. Motor de comportamento com rotina, curiosidade e limites de iniciativa.
4. Ampliar memória SQLite com resumo da história, fatos editáveis e recuperação semântica.
5. Mais expressões, gestos, reconhecimento de usuários opt-in e otimização de energia.
6. Testes 24/48/72h antes de operação contínua.
