# Chat comunitário

- [x] A entrada **Chat** aparece no menu de três pontos da tela inicial e abre a rota dedicada.
- [x] O usuário pode criar conta com username, nome de exibição e senha; o username é único e identifica a conta.
- [x] O usuário pode entrar novamente com username e senha; a sessão é persistida com JWT no DataStore.
- [x] O usuário pode iniciar uma conversa privada informando o username de outro usuário.
- [x] O backend evita conversas privadas duplicadas e impede conversa consigo mesmo.
- [x] O histórico de mensagens é persistido no PostgreSQL e exibido no app.
- [x] Novas mensagens são transmitidas por WebSocket autenticado, com reconexão automática.
- [ ] Assinar uma nova versão release com a chave original: depende do arquivo de keystore privado e das credenciais de assinatura, que não estão contidos no APK.
