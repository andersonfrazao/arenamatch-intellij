/*
 * Gestão de Time — prancheta (ARENA-42; extraído da página na ARENA-105).
 * Arrastar e soltar no computador; no celular o fluxo é tocar no jogador e depois na posição.
 */
(function () {
    "use strict";

    window.amDragAtleta = function (event, atletaId) {
        event.dataTransfer.setData("text/plain", String(atletaId));
        event.dataTransfer.effectAllowed = "move";
    };

    window.amDropAtleta = function (event, destino) {
        event.preventDefault();
        var atletaId = event.dataTransfer.getData("text/plain");
        if (atletaId && typeof window.moverAtletaPrancheta === "function") {
            window.moverAtletaPrancheta([{ name: "atletaId", value: atletaId }, { name: "destino", value: destino }]);
        }
    };

    window.amIrParaCampo = function () {
        var campo = document.querySelector(".gt-campo");
        if (!campo) {
            return;
        }
        var reduzido = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
        campo.scrollIntoView({ behavior: reduzido ? "auto" : "smooth", block: "center" });
    };
})();
