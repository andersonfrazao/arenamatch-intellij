/*
 * Arena Match — comportamento de apresentação do layout autenticado (ARENA-89).
 *
 * - Painel de notificações: abre/fecha pelo sino, fecha com Esc ou pelo botão
 *   fechar, mantém o estado aberto quando o painel é recriado por Ajax
 *   (WebSocket ou ações das notificações) e sincroniza aria-expanded.
 * - Teclado virtual: marca <html class="am-editando"> enquanto um campo de
 *   texto está focado, para a barra inferior sair da frente do campo.
 */
(function () {
    "use strict";

    if (window.amLayoutIniciado) {
        return;
    }
    window.amLayoutIniciado = true;

    var painelAberto = false;
    var movimentoReduzido = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

    function painel() {
        return document.getElementById("amNotifPanel");
    }

    function sino() {
        return document.getElementById("amBellBtn");
    }

    function aplicarEstado() {
        var p = painel();
        var b = sino();
        if (p) {
            p.classList.toggle("open", painelAberto);
        }
        if (b) {
            b.setAttribute("aria-expanded", painelAberto ? "true" : "false");
        }
    }

    var atualizandoNotificacoes = false;

    function focarPainel(p) {
        try {
            p.focus({ preventScroll: true });
        } catch (e) {
            p.focus();
        }
    }

    // Abre na hora, com o conteúdo que já está na tela; a lista é atualizada
    // em seguida pelo Ajax (ver o clique no sino).
    window.abrirPainelNotificacoes = function () {
        painelAberto = true;
        aplicarEstado();
        var p = painel();
        if (!p) {
            return;
        }
        p.scrollIntoView({ behavior: movimentoReduzido ? "auto" : "smooth", block: "start" });
        focarPainel(p);
    };

    // oncomplete do p:remoteCommand atualizarSininhoAoAbrirAjax: o painel foi
    // recriado; devolve o foco a ele se continuar aberto.
    window.notificacoesAtualizadas = function () {
        atualizandoNotificacoes = false;
        aplicarEstado();
        var p = painel();
        if (painelAberto && p) {
            focarPainel(p);
        }
    };

    window.fecharPainelNotificacoes = function (devolverFoco) {
        painelAberto = false;
        aplicarEstado();
        var b = sino();
        if (devolverFoco && b) {
            b.focus();
        }
    };

    document.addEventListener("click", function (event) {
        if (event.target.closest("[data-am-notif-close]")) {
            window.fecharPainelNotificacoes(true);
            return;
        }

        if (!event.target.closest("#amBellBtn")) {
            return;
        }

        if (painelAberto) {
            window.fecharPainelNotificacoes(false);
            return;
        }

        // Abre antes de buscar: no celular, esperar a resposta do servidor dava a
        // impressão de que o toque não tinha funcionado.
        window.abrirPainelNotificacoes();

        if (!atualizandoNotificacoes && typeof window.atualizarSininhoAoAbrirAjax === "function") {
            atualizandoNotificacoes = true;
            window.atualizarSininhoAoAbrirAjax();
        }
    });

    document.addEventListener("keydown", function (event) {
        if (event.key !== "Escape" || !painelAberto) {
            return;
        }
        // Diálogos do PrimeFaces tratam o próprio Esc.
        if (document.querySelector(".ui-dialog[aria-hidden='false'], .ui-dialog.ui-overlay-visible")) {
            return;
        }
        window.fecharPainelNotificacoes(true);
    });

    // O painel é recriado pelo Ajax (painelNotificacoes, ou painelNotificacoesGlobais
    // nas ações das notificações): reaplica o estado depois de cada atualização parcial.
    // Se a atualização falhar, o painel continua aberto com o conteúdo anterior.
    if (window.jQuery) {
        window.jQuery(document).on("pfAjaxComplete", function () {
            atualizandoNotificacoes = false;
            aplicarEstado();
        });
    }

    // Menu "Mais" da barra inferior (ARENA-105): painel com Meu Time, Vínculos,
    // Meus Dados, Suporte, Admin e Sair. Fecha com Esc, com o "x", tocando fora
    // ou ao escolher um item; o foco volta ao botão "Mais".
    function maisBotao() {
        return document.getElementById("amMaisBtn");
    }

    function maisPainel() {
        return document.getElementById("amMaisPainel");
    }

    function maisAberto() {
        var p = maisPainel();
        return !!p && !p.hidden;
    }

    function definirMais(aberto, devolverFoco) {
        var p = maisPainel();
        var b = maisBotao();
        var fundo = document.querySelector(".am-mais-fundo");
        if (!p || !b) {
            return;
        }
        p.hidden = !aberto;
        if (fundo) {
            fundo.hidden = !aberto;
        }
        b.setAttribute("aria-expanded", aberto ? "true" : "false");
        document.documentElement.classList.toggle("am-mais-aberto", aberto);
        if (aberto) {
            var primeiro = p.querySelector("a, button:not([data-am-mais-fechar])");
            (primeiro || p).focus();
        } else if (devolverFoco) {
            b.focus();
        }
    }

    document.addEventListener("click", function (event) {
        if (event.target.closest("#amMaisBtn")) {
            definirMais(!maisAberto(), false);
            return;
        }
        if (event.target.closest("[data-am-mais-fechar]")) {
            definirMais(false, true);
            return;
        }
        if (maisAberto() && event.target.closest("#amMaisPainel a")) {
            definirMais(false, false);
        }
    });

    document.addEventListener("keydown", function (event) {
        if (event.key === "Escape" && maisAberto()) {
            definirMais(false, true);
        }
    });

    var tiposTexto = /^(text|search|email|tel|url|password|number|date|datetime-local|time|month|week)$/;

    function campoEditavel(el) {
        if (!el || el.disabled || el.readOnly) {
            return false;
        }
        if (el.isContentEditable || el.tagName === "TEXTAREA") {
            return true;
        }
        return el.tagName === "INPUT" && tiposTexto.test(el.type || "text");
    }

    document.addEventListener("focusin", function (event) {
        document.documentElement.classList.toggle("am-editando", campoEditavel(event.target));
    });

    document.addEventListener("focusout", function () {
        window.setTimeout(function () {
            if (!campoEditavel(document.activeElement)) {
                document.documentElement.classList.remove("am-editando");
            }
        }, 0);
    });
})();
