# RbzTV — novidades

O histórico do OwnTV Mobile, até a versão 1.1.3 em que o RbzTV se baseia, está em `CHANGELOG_OWNTV.md`.

## v1.0.16

- **Mais bem avaliados na tela inicial**: uma fileira de filmes e uma de séries com os mais bem avaliados do TMDB que suas listas têm. Precisa da sua chave do TMDB e se renova uma vez por semana
- **Oscar na tela inicial**: os filmes indicados que suas listas têm, do mais recente ao mais antigo, com "Vencedor" ou "Indicado" no cartaz. "Ver todos" abre a lista completa, separada por ano
- **Em Ajustes › Tela inicial**, as novas fileiras podem ser ocultadas e ordenadas junto com as outras. Em perfis infantis, mostram só filmes e séries para a família
- **App bem menor**: cada versão agora tem dois arquivos. O principal é para celulares de 64 bits, que são quase todos; o que tem "32bits" no nome é para aparelhos antigos. A atualização pelo app escolhe o certo a partir desta versão
- **Pergunta antes de sair**: o gesto de voltar na tela inicial não fecha mais o app direto
- **Sincronização das listas continua com o app em segundo plano**, com um aviso nas notificações enquanto dura
- **Fechamento corrigido** quando uma lista de canais, do guia ou de séries fica menor ou vazia enquanto está na tela
- **Registro de erros mais completo**: o arquivo exportado diz por que o Android encerrou o app nas últimas vezes
- **Logos dos canais só dos guias e da sua lista**: a opção "Logos da coleção tv-logos" saiu dos Ajustes. Vale o logo do guia que estiver com "Usar os logotipos de canais deste guia" ligado; sem ele, o da lista
- **Placares renovados em Esportes**: o jogo do seu time em destaque, os jogos ao vivo no topo e uma lista por liga, que abre e fecha com um toque. As listas longas mostram as primeiras partidas e "Ver mais"
- **Encerrados do dia** ficam em uma lista própria, com o placar
- **Troca de dia nos Placares**: de 7 dias atrás até 14 dias à frente
- **Filtro de Esportes em uma folha só**, com as suas ligas e quantas partidas cada uma tem no dia. "Meus times" agora combina com as ligas escolhidas
- **Nos meus canais**: mostra só as partidas que passam nos seus canais, hoje e amanhã
- **Seguir ligas** com busca e o futebol separado por região
- **Detalhes da partida** nos cartões de esporte dos seus canais

## v1.0.15

- **Arrastar para baixo não atualiza mais as listas**; a atualização agendada continua igual
- **Tela inicial**: Esportes ao vivo, canais recentes, filmes favoritos e séries favoritas já vêm ligados em perfis novos
- **DNS 1.1.1.1** por padrão. Um DNS escolhido por você continua valendo
- **Listas em repositório privado do GitHub**: digite a chave em Ajustes › Fontes e guia
- **Tela inicial durante a sincronização**: cartazes do que já chegou e o andamento das listas. O Em alta aparece sozinho quando fica pronto
- **Logos de título legíveis no tema escuro**: letras pretas ou muito escuras ficam claras, também no player

## v1.0.14

- **Filmes e séries nas categorias do TMDB**: Ação, Comédia, Drama e as outras, iguais para todas as listas, mais Novelas, Turcas e Doramas nas séries. As pastas originais ficam juntas no fim, em "Pastas das listas"
- **Um cartaz por título**: as cópias de todas as listas se juntam pelo TMDB, mesmo com nomes diferentes. Versões de mesmo nome e anos diferentes ficam separadas
- **Pôsteres do TMDB** em filmes e séries reconhecidos; os outros mantêm o da lista
- **Fontes do filme em uma folha só**, separadas em Dublado e Legendado, com a qualidade medida no vídeo e "Tentar de novo" para as que não responderam
- **Conteúdo adulto oculto por padrão**, também na TV ao vivo e na busca. Para ver, ligue "Mostrar conteúdo adulto" em Ajustes
- **Trocar de temporada arrastando** os episódios para o lado
- **Séries organizadas em qualquer lista**: episódios que a lista não marca como série deixam de aparecer como filmes soltos e se juntam por série e temporada, a cada atualização da fonte
- **Mais jeitos de escrever o episódio**: "T1 EP2", "1x02", "Temporada 1 Episódio 2" e, em listas de séries ou animes, "EP 15"
- **Em alta na sua lista** passa a funcionar com listas M3U, que o app tratava como se só tivessem canais. É montado depois de adicionar ou atualizar a lista
- **Títulos do TMDB em português do Brasil** por padrão, para casar com os nomes da sua lista; outro idioma pode ser escolhido nos ajustes do TMDB
- **Cartão detalhado** volta a valer para o Em alta na tela inicial, com imagem, sinopse e botões; "Somente pôsteres" mantém a fileira
- **Canais sem repetição**: "ESPN", "ESPN FHD H.265" e as cópias das outras listas viram um canal só na TV ao vivo, na busca de canais do player e no Canal +/−. As cópias ficam em Fontes, com a lista de cada uma
- **Categorias iguais de listas diferentes** aparecem uma vez ("CANAIS: ESPN ⚽" e "Canais | ESPN"), com a contagem já somada. O Guia continua mostrando cada uma
- **Lista principal**: as outras listas só acrescentam os canais que ela não tem. O canal já conhecido vira fonte, e a categoria sem nada novo some. A principal é a primeira adicionada, ou a escolhida no menu da lista, em Ajustes › Playlists
- **Troca automática de fonte** passa por todas as listas, até 10 tentativas, começando pelos servidores que ainda não falharam
- **Filmes e episódios também trocam de fonte** quando o link não abre ou cai, no mesmo idioma e do ponto em que estavam. O próximo episódio vem de outra lista quando a primeira não o tem
- **Nomes de canais sem marcas de qualidade**: "ESPN FHD H.265" aparece como "ESPN" em todas as telas, e a busca mostra cada canal uma vez
- **Qualidade real em Fontes**: cada fonte mostra a resolução, o codec e os quadros por segundo lidos do próprio stream, não do nome. A medida fica guardada por 14 dias e também decide qual fonte é tentada primeiro. Fontes no mesmo servidor do canal em uso só são verificadas quando você pede
- **O canal abre pela melhor fonte**: a de melhor imagem que não trava, conforme o que o app mediu e o que você assistiu. A escolhida por você em Fontes vira a preferida depois de um minuto. No Wi-Fi, as fontes de outros servidores são medidas sozinhas enquanto você assiste. Canais com reprise mantêm a própria fonte
- **Fontes offline saem da lista**: ficam recolhidas no fim de Fontes e voltam a ser verificadas depois de 1 hora, 6 horas, 1 dia e 3 dias
- **Esportes: onde passa, no próprio card**: partidas ao vivo e próximas mostram o canal, com "Assistir" direto na melhor fonte a partir de meia hora antes; vale também para a tela inicial
- **Esportes: qualidade medida** na lista de canais da partida, em vez da que está no nome, com os canais offline fora da lista
- **Esportes: "Assistir" nos avisos** de gol, início e lembrete, e no placar fixo, que abre o canal
- **Esportes: a modalidade certa em cada card**: skate, boxe, surfe, futsal, tênis de mesa e outras têm nome próprio, lidas do título, da categoria do guia, do canal e da sinopse; filmes e séries não aparecem mais como esporte
- **Esportes: escudos dos clubes do NBB e fotos de lutadores**: sem foto, aparece a bandeira do país
- **Esportes: placar final nas reprises**, com o dia do jogo. Fica sem placar quando não dá para saber qual jogo é, como em clássicos antigos
- **Organizar categorias novas**: em Categorias, veja quantos canais de cada lista viraram fonte e quantos são novos, e junte as categorias novas às originais ou a uma com o nome que quiser, com sugestões. Segurar uma categoria também oferece "Juntar a outra categoria". A escolha é por nome e continua valendo quando a lista é atualizada. O Guia continua mostrando cada uma
- **Animes: nota do MyAnimeList e episódios filler**: a página do anime mostra a nota e a posição no MyAnimeList, da temporada aberta, e a lista marca os episódios filler e os de resumo. Os dados vêm do Tenrai, que substitui o Jikan, encerrado em outubro de 2026, e ficam guardados no aparelho. Sem certeza de qual é o anime ou o episódio, nada aparece
- **Temporadas certas nas séries**: quando a lista mistura contagens (Boruto com 26 temporadas, "S26E287"), a página da série põe cada episódio na temporada em que o TMDB o tem. Acontece ao abrir a série e de novo quando a lista muda, sem mexer nela; o progresso fica. Um episódio cujo número não diz qual ele é fica onde a lista o pôs
- **Qualidade de cada fonte do episódio**: ao abrir as fontes de um episódio, cada uma mostra a resolução e o codec lidos do próprio stream, e a lista passa a mostrar a da fonte que vai tocar
- **Dublado e Legendado mais claros**: cada episódio diz o idioma que vai tocar, e a página avisa quando a temporada só existe em um deles
- **Animes na Ordem de Exibição Original**: quando o TMDB tem esse grupo de episódios, as temporadas seguem ele (Boruto em 8 temporadas, em vez de uma só), na página, no próximo episódio, no player, no Início e nos downloads. Sem esse grupo, uma temporada única é dividida onde a exibição parou por 5 meses ou mais (Jujutsu Kaisen em 3). O grupo precisa da sua chave do TMDB
- **Animes por gênero**: a categoria de animes também aparece dividida em Ação, Aventura, Comédia, Isekai e outras, pelos gêneros do MyAnimeList, cada anime em todos os seus. Quem não está no MyAnimeList fica em "Outros animes e desenhos". Nomes em português são procurados no TMDB aos poucos, uma vez só
- **Montar agora**, em Ajustes › Início, refaz o destaque e mostra o resultado da última tentativa

## v1.0.13

- **Esportes usa o mesmo guia da tela Guia**: vale a ordem das suas fontes de EPG, e um canal brasileiro não recebe mais a programação do homônimo americano. Vale também para os canais sugeridos na página da partida
- **Placar** também quando o guia divide uma partida longa em dois programas

## v1.0.12

- **Pesquisa em "Todos"** na Biblioteca, para filmes e séries
- **Categorias iguais reunidas**: uma categoria dividida em várias listas vira uma só prateleira
- **Esportes**: cada partida em um só card, no canal que o guia brasileiro indica, e reprises identificadas

## v1.0.11

- **Episódios sem repetição**: cada episódio aparece uma vez, com título, imagem e sinopse; as etiquetas DUB, LEG e 4K abrem a lista de versões
- **Idioma da série**: Dublado ou Legendado no topo da página, com a outra versão quando só ela existe
- **Progresso por episódio**, seja qual for a versão assistida, e o próximo episódio nunca é uma cópia do mesmo
- **Baixar temporada** salva uma versão de cada episódio
- **Séries repetidas** aparecem uma só vez na Biblioteca, com os episódios reunidos

## v1.0.10

- **Biblioteca em prateleiras**: uma fileira de pôsteres por categoria, com "Ver todos"; o menu inferior passa a dizer Biblioteca
- **Categorias sempre à vista** em Filmes e Séries, com nomes curtos ("Ação" no lugar de "Filmes | Ação") e um botão que abre todas
- **Cada filme uma só vez** na lista, com o título limpo; dublado, legendado e 4K são escolhidos na página do filme
- **Filtro de idioma**: Todos, Dublado ou Legendado
- **Pôsteres sem a etiqueta da lista** por cima da imagem

## v1.0.9

- **Escudos e placar** de times americanos que o guia chama pelo lugar, como Jacksonville State
- **Cards de esporte** com a modalidade certa quando o guia só traz os dois times
- **Próximos jogos** no lugar de "Começa em breve" quando as partidas são de amanhã

## v1.0.8

- **Esporte nos seus canais em cards**: escudos dos dois lados, canal e quanto falta, com placar e tempo de jogo quando a partida está em andamento, mesmo de campeonatos que você não segue
- **Reprises** mostram os escudos, sem placar
- **Escudos que faltavam**: clubes sem imagem, como os da Copa do Brasil, passam a usar o escudo da página do clube na Wikipédia; vale também para basquete, vôlei e outros esportes

## v1.0.7

- **Esporte nos seus canais** mostra cada canal uma só vez, separa futebol americano de futebol, deixa filmes de fora e segue o filtro escolhido
- **Próximos jogos** com o nome completo dos clubes e o mês na data
- **Logos novos** também em Esportes

## v1.0.6

- **Esportes encontra os clubes brasileiros** como os guias os escrevem, a começar por Athletico e Atlético Mineiro
- **Canais prováveis** de cada campeonato (Globo, SporTV, Premiere, ESPN, Record, TNT e outros), mesmo sem guia
- **Busca de canais automática** ao abrir a partida, até dois dias antes, com uma linha por canal
- **Próximos jogos** quando não há partida hoje nem amanhã
- **Seguir campeonatos brasileiros** com um toque na primeira abertura

## v1.0.5

- **Logos dos canais** feitos para fundo escuro, da coleção tv-logos, com o logo da sua lista como reserva; pode ser desligado em Ajustes avançados

## v1.0.4

- **Troca automática de fonte**: quando um canal para, o app tenta as outras cópias dele
- **Favoritar com um toque** no coração, direto na lista de TV
- **Início**: a capa termina sem emenda, o último canal deixa de disputar atenção com o botão Continuar e "Ver todos" volta para a margem
- **Esportes no menu inferior**, entre TV ao vivo e Filmes
- **Contador das categorias** igual ao número de canais da lista, sem as cópias

## v1.0.3

- **Esportes no menu principal**, com placares, jogos e tabelas
- **Campeonatos brasileiros**: Séries A, B, C e D, Copa do Brasil, Supercopa, Copa do Nordeste, Paulista, Carioca, Mineiro e Gaúcho

## v1.0.2

- **Capa no Início**: o filme ou a série em andamento abre a tela, com o botão Continuar
- **Último canal** em um cartão mais baixo, com o logo e o programa atual
- **Meus canais sempre visível**, com um botão para adicionar e o atalho Ver todos
- **Em alta na sua lista** de volta ao Início
- **Topo mais simples**: só transmitir e menu; a troca de lista fica no menu

## v1.0.1

- **Início mais limpo**: só o último canal, seus canais e o que você estava assistindo; as outras linhas podem ser ligadas em Ajustes avançados
- **TV sem a linha de busca**, que já está na barra inferior; a ordenação virou um botão ao lado das categorias
- **Nove ícones do RbzTV** para escolher em Ajustes avançados, no lugar dos do OwnTV
- **Nome RbzTV** em todo o app

## v1.0.0

- **Primeira versão do RbzTV**, baseada no OwnTV Mobile 1.1.3
- **Início** com o último canal, seus canais e o que você estava assistindo
- **TV** com o vídeo no topo e as categorias logo abaixo
- **Menu** simplificado, com a sua lista em destaque
- **Canais e filmes repetidos** aparecem uma vez só por categoria
