/*
 * ARENA-123: copia o código Pix copia e cola da tela "Pagamento via Pix". Usa a Clipboard API e, onde ela não está
 * disponível (WebView sem permissão, http), seleciona o texto e usa execCommand('copy').
 */
(function () {
    'use strict';

    function rotulo(botao) {
        return botao ? botao.querySelector('.ui-button-text') || botao.querySelector('span') : null;
    }

    function avisar(texto) {
        var aviso = document.getElementById('pixCopiado');
        if (aviso) {
            aviso.textContent = texto;
        }
    }

    window.AmPix = {
        copiar: function (botao) {
            var campo = document.getElementById('pixCodigo');
            if (!campo) {
                return;
            }
            var ok = function () {
                avisar('Código copiado. Agora cole no app do seu banco.');
                var r = rotulo(botao);
                if (r) {
                    r.textContent = 'Copiado!';
                    setTimeout(function () { r.textContent = 'Copiar código'; }, 2500);
                }
            };
            var alternativa = function () {
                campo.focus();
                campo.select();
                campo.setSelectionRange(0, campo.value.length);
                var copiou = false;
                try {
                    copiou = document.execCommand('copy');
                } catch (e) {
                    copiou = false;
                }
                if (copiou) {
                    ok();
                } else {
                    avisar('Selecione o código e copie manualmente.');
                }
            };
            if (navigator.clipboard && window.isSecureContext) {
                navigator.clipboard.writeText(campo.value).then(ok, alternativa);
            } else {
                alternativa();
            }
        }
    };
})();
