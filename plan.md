# Integração do ChatRM no app

## Objetivo
Disponibilizar no menu inicial, pelo botão de três pontos, um chat comunitário com conta por username e senha, conversas privadas iniciadas pelo username e troca de mensagens persistida no backend ChatRM.

## Implementação
- O backend `ChatRM` permanece como serviço Node/Express com PostgreSQL, JWT, bcrypt e WebSocket.
- O app Android usa a URL pública `https://chatrm-eqjs.onrender.com` por padrão, mantendo override por `CHAT_SERVER_URL`/`local.properties`.
- O cliente Android armazena apenas o token JWT e o perfil serializado no DataStore, nunca a senha.
- Conversas privadas são idempotentes no backend: abrir novamente a mesma dupla retorna a conversa existente.
- Mensagens são carregadas por HTTP e recebidas por WebSocket autenticado, com reconexão automática.

## Estrutura
- `ChatRM/src/server.js`: autenticação, conversas, mensagens, broadcast e WebSocket.
- `ChatRM/schema.sql`: usuários, conversas, participantes e mensagens.
- `Redmsc/app/.../chat/ChatRepository.kt`: API HTTP/WebSocket e sessão local.
- `Redmsc/app/.../chat/ChatViewModel.kt`: estado, reconexão e ações do usuário.
- `Redmsc/app/.../ui/screens/ChatScreen.kt`: autenticação, lista, conversa e composição visual.
- `Redmsc/app/.../ui/component/TopAppBarOverflowMenu.kt`: entrada Chat no menu de overflow.
