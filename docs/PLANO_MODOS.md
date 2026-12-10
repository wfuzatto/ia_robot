# Plano do IA Robot: IA e Tamagotchi

## Contrato comum

O mesmo Nilo mantém nome, humor de 10 segundos, humor de 24 horas, cuidados, sono, sujeira diária e memória local. A troca de modo não apaga dados nem recria o personagem. O botão de modo fica no topo e a seleção é salva no aparelho.

## Modo Tamagotchi

- Interações por toque, inclinação, luz e proximidade, com expressões e tons curtos. Nenhum TTS ou LLM é necessário.
- Microfone desligado; câmera opcional somente acordado. Proximidade indica objeto muito perto do telefone, não presença de alguém no cômodo.
- Respostas programadas para carinho, cutucada, limpar sujeira, queda e acordar; ampliar a variedade sem depender de inferência.

## Modo IA

- Mantém as mesmas reações rápidas e o mesmo humor. Vosk local escuta a chamada; TTS local fala quando disponível.
- Uma opção separada ativa a LLM GGUF. Desligada ou sem GGUF, o app responde com piadas e frases programadas sem esperar o modelo. Ligada, perguntas sem resposta programada seguem para o modelo já carregado no processo.
- Durante TTS, a captura fica aberta e seus resultados e o eco curto após a fala são descartados. A câmera pausa durante inferência e sono.
- Com a tela apagada, o serviço fala respostas usando uma voz portuguesa local, carregada sob demanda; se nenhuma voz offline estiver instalada, a resposta continua disponível na notificação.

## Transição suave

1. Trocar para Tamagotchi cancela uma geração em curso, para escuta e TTS, mantém rosto, memória e humor e toca um tom de confirmação.
2. Trocar para IA reinicia apenas os recursos necessários: TTS e escuta, e carrega o GGUF salvo somente quando necessário.
3. A interface esconde controles de conversa no Tamagotchi; o donut superior continua mostrando a emoção atual e o humor diário em ambos os modos.
4. Ao dormir, o rosto fixa o olhar, a câmera fecha e a escuta pausa. Ao acordar, só os recursos do modo selecionado voltam.

## Próximas validações e evolução

1. Conferir no Moto G06 duas chamadas seguidas no modo IA e a troca IA → Tamagotchi → IA. Medir captura, uso de RAM e latência com a LLM ligada e desligada.
2. Ajustar padrões dos tons e adicionar mais brincadeiras fixas, mantendo um limite para não repetir som continuamente.
3. Usar o sensor de proximidade como gesto de curta distância com proteção contra bolso/capa, sem tratá-lo como detector de pessoas no ambiente.
4. Depois dos testes de uso, avaliar vozes locais adicionais pelo custo de CPU, RAM e atraso. A voz personalizada fica para uma etapa posterior.
5. Manter `ServoActuatorPort` como limite de hardware; só implementar transporte para servos quando houver placa, alimentação e protocolo definidos.
