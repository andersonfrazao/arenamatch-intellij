/*
 * ARENA-101: convidar o adversário de uma partida externa para o Arena Match.
 * Tudo acontece no celular do representante: a mensagem (com os links da Play Store e do site) e o flyer
 * são montados aqui e enviados pelo compartilhamento do aparelho ou pelo WhatsApp. O app não guarda o
 * contato do adversário e não envia nada sozinho.
 */
(function (window, document) {
    "use strict";

    const LINK_LOJA = "https://play.google.com/store/apps/details?id=br.app.arenamatch";
    const LINK_SITE = "https://www.arenamatch.app.br";
    const BOLA = "⚽";
    const CELULAR = "📲";
    const GLOBO = "🌐";
    const CHAVE = "🔑";

    let mensagem = "";
    let arquivo = null;
    let blob = null;
    let previa = null;
    let gatilho = null;

    function texto(raiz, seletor) {
        const elemento = raiz ? raiz.querySelector(seletor) : null;
        return elemento ? elemento.textContent.trim() : "";
    }

    function montarMensagem(botao) {
        const jogo = botao.closest(".agenda-evento, .flyer-jogo");
        const dados = jogo ? jogo.querySelector(".flyer-match-data") : null;
        const adversario = botao.dataset.conviteAdversario || "adversário";
        const meuTime = botao.dataset.conviteMeuTime || "";
        // ARENA-73: o código liga os jogos registrados ao time quando ele se cadastra.
        const codigo = /^[A-Z0-9]{8}$/.test(botao.dataset.conviteCodigo || "") ? botao.dataset.conviteCodigo : "";
        const situacao = texto(dados, ".flyer-situacao") || "AGENDADO";
        const data = texto(dados, ".flyer-date");
        const hora = texto(dados, ".flyer-time");
        const golsMandante = texto(dados, ".flyer-score-home");
        const golsVisitante = texto(dados, ".flyer-score-away");

        let sobreOJogo;
        if (situacao === "AGENDADO") {
            sobreOJogo = "Nosso jogo está marcado para " + data + (hora ? " às " + hora : "") + ".";
        } else if (golsMandante !== "" && golsVisitante !== "") {
            sobreOJogo = "Valeu pelo jogo de " + data + ": " + texto(dados, ".flyer-home-name") + " " + golsMandante
                + " x " + golsVisitante + " " + texto(dados, ".flyer-away-name") + ".";
        } else {
            sobreOJogo = "Valeu pelo jogo de " + data + ".";
        }

        const linhasCodigo = codigo
            ? ["", CHAVE + " No cadastro, use o código " + codigo + " para trazer o histórico dos nossos jogos."]
            : [];
        const linkSite = codigo ? LINK_SITE + "/cadastro.xhtml?convite=" + codigo : LINK_SITE;

        return [
            "Fala, " + adversario + "! " + BOLA,
            sobreOJogo,
            "",
            "A gente organiza nossos amistosos pelo Arena Match: agenda, desafios e placar dos jogos de futebol amador. "
                + "Cadastre o seu time também e vamos marcar os próximos por lá!"
        ].concat(linhasCodigo, [
            "",
            CELULAR + " Baixe o app: " + LINK_LOJA,
            GLOBO + " Ou cadastre pelo navegador: " + linkSite
        ]).concat(meuTime ? ["", "Abraço, " + meuTime + "."] : []).join("\n");
    }

    function elemento(id) {
        return document.getElementById(id);
    }

    function preencherDialogo(adversario) {
        elemento("conviteIntro").textContent = "Envie o convite para o " + adversario
            + ". A mensagem leva o link do app na Play Store e o endereço do site.";
        elemento("conviteMensagem").textContent = mensagem;
        elemento("conviteWhatsapp").href = "https://wa.me/?text=" + encodeURIComponent(mensagem);

        const imagem = elemento("conviteImagem");
        elemento("convitePrevia").hidden = !arquivo;
        if (arquivo) {
            if (previa) {
                URL.revokeObjectURL(previa);
            }
            previa = URL.createObjectURL(blob);
            imagem.src = previa;
            imagem.alt = "Flyer do convite para o " + adversario;
        }

        // Compartilhar aparece só onde o aparelho compartilha (celular em HTTPS ou localhost). O link do WhatsApp
        // só leva texto: quando a imagem pode ir pelo compartilhamento, o botão diz isso; quando não pode, a dica
        // explica como anexar a imagem.
        // No app Android, a imagem vai pelo canal do app (ARENA-104) e o "Baixar imagem" não funciona no WebView.
        const noApp = window.ArenaMatchFlyer.noApp();
        const podeCompartilhar = typeof navigator.share === "function" || (noApp && !!arquivo);
        const podeImagem = !!arquivo && window.ArenaMatchFlyer.podeCompartilharArquivo(arquivo);
        elemento("conviteCompartilhar").hidden = !podeCompartilhar;
        elemento("conviteBaixar").hidden = !arquivo || noApp;
        elemento("conviteCompartilharTexto").textContent = podeImagem ? "Enviar convite com imagem" : "Compartilhar mensagem";
        elemento("conviteWhatsappTexto").textContent = podeImagem ? "Só a mensagem no WhatsApp" : "Enviar no WhatsApp";
        elemento("conviteDica").hidden = !arquivo || podeImagem;
        restaurarCopiar();
    }

    async function abrir(botao) {
        if (!botao || botao.disabled) {
            return;
        }
        gatilho = botao;
        botao.disabled = true;
        botao.classList.add("ui-state-disabled");
        try {
            mensagem = montarMensagem(botao);
            arquivo = null;
            blob = null;
            try {
                const resultado = await window.ArenaMatchFlyer.renderizar(botao, "convite");
                arquivo = resultado.file;
                blob = resultado.blob;
            } catch (erro) {
                // Sem a imagem, o convite segue só com a mensagem.
                arquivo = null;
            }
            preencherDialogo(botao.dataset.conviteAdversario || "adversário");
            if (window.PF) {
                window.PF("conviteDialog").show();
            }
        } finally {
            botao.disabled = false;
            botao.classList.remove("ui-state-disabled");
        }
    }

    function avisar(texto) {
        const status = elemento("conviteStatus");
        if (status) {
            status.textContent = texto;
            status.hidden = false;
        }
    }

    async function compartilhar() {
        if (arquivo && window.ArenaMatchFlyer.noApp()) {
            try {
                await window.ArenaMatchFlyer.compartilharNoApp(arquivo, mensagem);
            } catch (erro) {
                avisar("Não foi possível compartilhar por aqui. Use Enviar no WhatsApp ou Copiar mensagem.");
            }
            return;
        }
        if (typeof navigator.share !== "function") {
            return;
        }
        const comImagem = arquivo && window.ArenaMatchFlyer.podeCompartilharArquivo(arquivo);
        const dados = comImagem
            ? { files: [arquivo], title: "Convite Arena Match", text: mensagem }
            : { title: "Convite Arena Match", text: mensagem };
        try {
            await navigator.share(dados);
        } catch (erro) {
            if (!erro || erro.name !== "AbortError") {
                avisar("Não foi possível compartilhar por aqui. Use Enviar no WhatsApp ou Copiar mensagem.");
            }
        }
    }

    function restaurarCopiar() {
        const rotulo = elemento("conviteCopiarTexto");
        if (rotulo) {
            rotulo.textContent = "Copiar mensagem";
        }
        const status = elemento("conviteStatus");
        if (status) {
            status.hidden = true;
            status.textContent = "";
        }
    }

    function copiarPorSelecao() {
        const campo = document.createElement("textarea");
        campo.value = mensagem;
        campo.setAttribute("readonly", "readonly");
        campo.style.position = "fixed";
        campo.style.opacity = "0";
        document.body.appendChild(campo);
        campo.select();
        let copiou = false;
        try {
            copiou = document.execCommand("copy");
        } catch (erro) {
            copiou = false;
        }
        campo.remove();
        return copiou;
    }

    async function copiar() {
        let copiou = false;
        try {
            if (navigator.clipboard && window.isSecureContext) {
                await navigator.clipboard.writeText(mensagem);
                copiou = true;
            }
        } catch (erro) {
            copiou = false;
        }
        if (!copiou) {
            copiou = copiarPorSelecao();
        }
        if (copiou) {
            elemento("conviteCopiarTexto").textContent = "Mensagem copiada";
            avisar("Mensagem copiada. É só colar na conversa com o adversário.");
        } else {
            avisar("Não foi possível copiar. Selecione o texto da mensagem e copie manualmente.");
        }
    }

    function baixar() {
        if (!blob || !arquivo) {
            return;
        }
        const link = document.createElement("a");
        link.href = URL.createObjectURL(blob);
        link.download = arquivo.name;
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.setTimeout(function () { URL.revokeObjectURL(link.href); }, 1000);
    }

    // Ao fechar, o foco volta ao botão "Convidar adversário" que abriu o diálogo.
    function aoFechar() {
        if (gatilho && document.body.contains(gatilho)) {
            gatilho.focus({ preventScroll: true });
        }
        gatilho = null;
    }

    window.ArenaMatchConvite = {
        abrir: abrir,
        compartilhar: compartilhar,
        copiar: copiar,
        baixar: baixar,
        aoFechar: aoFechar
    };
})(window, document);
