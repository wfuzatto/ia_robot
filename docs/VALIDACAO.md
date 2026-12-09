# Protocolo de validação Moto G06

## Aceite da v0.1
- Compilar debug e rodar testes unitários.
- Confirmar ABI arm64 e RAM física (RAM Boost não conta).
- Instalar, iniciar sem modelo e testar olhos, toque, sono e retorno.
- Importar GGUF Qwen3.5-0.8B e Qwen3-0.6B separadamente; testar 2, 4, 6, 8 threads com a mesma pergunta.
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
4. Memória SQLite com edição, remoção e recuperação por relevância.
5. Mais expressões, gestos, reconhecimento de usuários opt-in e otimização de energia.
6. Testes 24/48/72h antes de operação contínua.
