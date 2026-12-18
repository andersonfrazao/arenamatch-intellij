/*
 * ARENA-122: cartão de crédito digitado na tela "Minha assinatura".
 *
 * O formulário é o Card Payment Brick do Mercado Pago: os campos do cartão são do próprio Mercado Pago e o número
 * nunca passa pelo Arena Match. O Brick devolve um token de uso único, que vai para o Bean pelo p:remoteCommand
 * "amAssinarCartao" (parâmetro tokenCartao). O Bean responde em args.ok; com sucesso, a página é redirecionada para
 * o retorno, que acompanha a confirmação do pagamento.
 *
 * No gateway simulado não há Brick: o "cartão de teste" escolhido na tela vira o token fictício.
 */
(function () {
    'use strict';

    var SDK = 'https://sdk.mercadopago.com/js/v2';
    var controle = null;
    var resolverEnvio = null;
    var carregandoSdk = null;

    function carregarSdk() {
        if (window.MercadoPago) {
            return Promise.resolve();
        }
        if (!carregandoSdk) {
            carregandoSdk = new Promise(function (ok, falha) {
                var s = document.createElement('script');
                s.src = SDK;
                s.async = true;
                s.onload = ok;
                s.onerror = function () {
                    carregandoSdk = null;
                    falha(new Error('sdk'));
                };
                document.head.appendChild(s);
            });
        }
        return carregandoSdk;
    }

    function desmontar() {
        if (controle && typeof controle.unmount === 'function') {
            try {
                controle.unmount();
            } catch (e) {
                // o contêiner já saiu da página (atualização Ajax)
            }
        }
        controle = null;
    }

    function falhaFormulario(el) {
        el.innerHTML = '<div class="am-alert am-alert--danger" role="alert"><i class="fas fa-triangle-exclamation" aria-hidden="true"></i>'
            + '<span>Não foi possível carregar o formulário do cartão. Recarregue a página ou pague com Pix.</span></div>';
    }

    /** Envia o token ao Bean; resolve com true quando o pagamento foi aceito (a página vai ser redirecionada). */
    function enviar(token) {
        return new Promise(function (resolve) {
            resolverEnvio = resolve;
            window.amAssinarCartao([{ name: 'tokenCartao', value: token }]);
        });
    }

    window.AmCartao = {
        montar: function (id) {
            var el = document.getElementById(id);
            if (!el) {
                return;
            }
            desmontar();
            var chave = el.getAttribute('data-chave');
            var valor = Number(el.getAttribute('data-valor'));
            // O e-mail é o do campo da nossa tela; informado aqui, o formulário do Mercado Pago não pede de novo.
            var email = el.getAttribute('data-email') || '';
            var textoBotao = el.getAttribute('data-botao') || 'Assinar';
            if (!chave) {
                falhaFormulario(el);
                return;
            }
            carregarSdk().then(function () {
                if (!document.body.contains(el)) {
                    return null;
                }
                var mp = new window.MercadoPago(chave, { locale: 'pt-BR' });
                var inicial = { amount: valor };
                if (email) {
                    inicial.payer = { email: email };
                }
                return mp.bricks().create('cardPayment', id, {
                    initialization: inicial,
                    customization: {
                        visual: {
                            style: { theme: 'dark', customVariables: { baseColor: '#0ea5e9', borderRadiusMedium: '8px' } },
                            texts: { formTitle: 'Cartão de crédito', formSubmit: textoBotao }
                        },
                        // Assinatura recorrente: só cartão de crédito (sem débito nem pré-pago), sem parcelamento.
                        paymentMethods: { types: { excluded: ['debit_card', 'prepaid_card'] }, maxInstallments: 1 }
                    },
                    callbacks: {
                        onReady: function () {
                            el.setAttribute('data-pronto', 'true');
                        },
                        onError: function (erro) {
                            // Sem dados do cartão no console: só o tipo do erro.
                            if (window.console) {
                                console.warn('Formulário do cartão:', erro && erro.type);
                            }
                        },
                        onSubmit: function (dados) {
                            return enviar(dados.token).then(function (ok) {
                                if (!ok) {
                                    throw new Error('pagamento não concluído');
                                }
                            });
                        }
                    }
                }).then(function (c) {
                    controle = c;
                });
            }).catch(function () {
                falhaFormulario(el);
            });
        },

        /** Gateway simulado: o valor do cartão de teste escolhido é o token fictício. */
        enviarSimulado: function (botao) {
            var marcado = document.querySelector('[id$="cartaoTeste"] input:checked');
            var token = marcado ? marcado.value : 'SIM-CARTAO-APROVADO';
            if (botao) {
                botao.disabled = true;
            }
            enviar(token).then(function (ok) {
                if (!ok && botao) {
                    botao.disabled = false;
                }
            });
        },

        /** oncomplete do p:remoteCommand. */
        concluido: function (args) {
            var ok = !!(args && args.ok);
            if (resolverEnvio) {
                var r = resolverEnvio;
                resolverEnvio = null;
                r(ok);
            }
        }
    };
})();
