/*
 * Cadastro e edição de dados do time (ARENA-91).
 * As funções ficam globais porque são chamadas por onclick/oncomplete do
 * XHTML e por PrimeFaces.current().executeScript() no CadastroBean.
 */
(function () {
    'use strict';

    var ID_CABECALHO = 'formCadastro:wizardHeader';
    /* O p:growl "formCadastro:msgs" desenha as mensagens neste contêiner, no fim do body. */
    var ID_AVISOS = 'formCadastro:msgs_container';

    function rolagem() {
        var reduzir = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        return reduzir ? 'auto' : 'smooth';
    }

    function etapaAtual() {
        var cabecalho = document.getElementById(ID_CABECALHO);
        return cabecalho ? cabecalho.getAttribute('data-etapa') : null;
    }

    /* As mensagens de campo obrigatório têm resumo igual ao detalhe; no aviso
       flutuante o texto apareceria duas vezes. Mantém só o título nesses casos. */
    function esconderDetalheRepetido() {
        var avisos = document.getElementById(ID_AVISOS);
        if (!avisos) {
            return;
        }
        Array.prototype.forEach.call(avisos.querySelectorAll('.ui-growl-message'), function (mensagem) {
            var titulo = mensagem.querySelector('.ui-growl-title');
            var detalhe = mensagem.querySelector('p');
            if (titulo && detalhe && titulo.textContent.trim() === detalhe.textContent.trim()) {
                detalhe.hidden = true;
            }
        });
    }

    var etapaAnterior = null;
    document.addEventListener('DOMContentLoaded', function () {
        etapaAnterior = etapaAtual();
    });
    window.addEventListener('load', esconderDetalheRepetido);
    if (window.jQuery) {
        window.jQuery(document).on('pfAjaxComplete', esconderDetalheRepetido);
    }

    /* Escudo do time (ARENA-107). No PrimeFaces 14, allowTypes/sizeLimit do
       p:fileUpload só valem no navegador com a validação no cliente ligada, e ela
       está desligada no projeto. Sem isto, qualquer arquivo subia e, acima do limite
       do Tomcat, a tela travava no progresso. A regra real continua no EscudoTimeService. */
    var ESCUDO_EXTENSOES = /\.(jpe?g|png|webp)$/i;
    var ESCUDO_TIPOS = /^image\/(jpeg|png|webp)$/i;
    var ESCUDO_TAMANHO_MAXIMO = 2 * 1024 * 1024;

    function avisarErro(titulo, detalhe) {
        var avisos = window.PrimeFaces && PrimeFaces.widgets.avisosCadastro;
        if (avisos) {
            avisos.show([{ summary: titulo, detail: detalhe, severity: 'error' }]);
        }
    }

    /* onAdd do p:fileUpload: só chama callback (que envia) se o arquivo for válido. */
    window.cadastroValidarEscudo = function (arquivo, callback) {
        var nome = arquivo && arquivo.name ? arquivo.name : '';
        var tipo = arquivo && arquivo.type ? arquivo.type : '';
        var erro = null;
        if (!ESCUDO_EXTENSOES.test(nome) || (tipo && !ESCUDO_TIPOS.test(tipo))) {
            erro = 'Envie uma imagem JPG, PNG ou WEBP.';
        } else if (arquivo.size > ESCUDO_TAMANHO_MAXIMO) {
            erro = 'O escudo deve ter no máximo 2 MB.';
        }
        if (erro) {
            avisarErro('Escudo não enviado', erro + (nome ? ' Arquivo escolhido: ' + nome + '.' : ''));
            return;
        }
        callback(arquivo);
    };

    /* As mensagens flutuam no topo (p:growl). Quando há campo com erro fora da
       tela, traz o primeiro para o meio da tela, sem abrir o teclado. */
    window.cadastroMostrarMensagens = function () {
        var campo = document.querySelector('#cadCartao .ui-state-error');
        if (!campo) {
            return;
        }
        var area = campo.getBoundingClientRect();
        var alturaTela = window.innerHeight || document.documentElement.clientHeight;
        if (area.top < 0 || area.bottom > alturaTela) {
            campo.scrollIntoView({ behavior: rolagem(), block: 'center' });
        }
    };

    /* Depois de Próximo/Voltar: etapa nova começa do topo, com o foco no
       título; se a etapa não mudou (validação), mostra o primeiro campo com erro. */
    /* Números das etapas clicáveis. Para pular etapas, anda uma de cada vez com
       o mesmo next()/back() dos botões, para que cada etapa passe pelas mesmas
       validações do Próximo (campos obrigatórios e regras do servidor). */
    var ORDEM_ETAPAS = ['responsavel', 'time', 'agenda'];
    var etapaDestino = null;
    var etapaAntesDoPasso = null;

    function darPassoAteDestino() {
        etapaAntesDoPasso = etapaAtual();
        var atual = ORDEM_ETAPAS.indexOf(etapaAntesDoPasso);
        var destino = ORDEM_ETAPAS.indexOf(etapaDestino);
        var assistente = window.PF ? PF('wiz') : null;
        if (!assistente || atual < 0 || destino < 0 || atual === destino) {
            etapaDestino = null;
            return;
        }
        if (destino > atual) {
            assistente.next();
        } else {
            assistente.back();
        }
    }

    window.cadastroIrParaEtapa = function (etapa) {
        if (etapaDestino || etapa === etapaAtual()) {
            return;
        }
        etapaDestino = etapa;
        darPassoAteDestino();
    };

    window.cadastroAposNavegar = function () {
        var etapa = etapaAtual();
        if (etapaDestino) {
            if (etapa !== etapaDestino && etapa !== etapaAntesDoPasso) {
                /* Andou uma etapa e ainda não chegou. O widget só atualiza a etapa
                   atual depois deste oncomplete, por isso o próximo passo vai no setTimeout. */
                setTimeout(darPassoAteDestino, 0);
                return;
            }
            etapaDestino = null;
            if (etapa === etapaAntesDoPasso) {
                /* Parou numa validação, talvez numa etapa intermediária: mostra o erro. */
                etapaAnterior = etapa;
                window.cadastroMostrarMensagens();
                return;
            }
            /* Chegou: segue o tratamento normal abaixo (topo da etapa e foco no título). */
        }
        if (etapa && etapa !== etapaAnterior) {
            etapaAnterior = etapa;
            var cartao = document.getElementById('cadCartao');
            if (cartao) {
                cartao.scrollIntoView({ behavior: rolagem(), block: 'start' });
            }
            var titulo = document.querySelector('#cadCartao .cad-etapa-titulo');
            if (titulo) {
                titulo.focus({ preventScroll: true });
            }
            return;
        }
        window.cadastroMostrarMensagens();
    };

    /* Chamado pelo CadastroBean quando a etapa Time não passa na validação do
       servidor (endereço incompleto). Leva o usuário à luneta e repete ali a
       mensagem, que continua junto do campo depois que o aviso flutuante some. */
    window.focarLunetaCep = function () {
        var botao = document.getElementById('formCadastro:botaoBuscarCep');
        if (!botao) {
            return;
        }

        var aviso = document.getElementById('cadCepAviso');
        if (aviso) {
            var avisos = document.getElementById(ID_AVISOS);
            var erro = avisos && avisos.querySelector('.ui-growl-error .ui-growl-message');
            var detalhe = erro && (erro.querySelector('p') || erro.querySelector('.ui-growl-title'));
            aviso.textContent = (detalhe && detalhe.textContent.trim())
                || 'Busque o endereço pelo CEP (luneta) ou use a localização atual do smartphone.';
        }

        botao.scrollIntoView({ behavior: rolagem(), block: 'center' });
        botao.focus({ preventScroll: true });
        botao.classList.add('cad-cep-destaque');
        setTimeout(function () {
            botao.classList.remove('cad-cep-destaque');
        }, 5000);
    };

    window.obterLocalizacaoAtual = function () {
        if (!navigator.geolocation) {
            alert('Seu navegador não permite usar a localização atual.');
            return;
        }

        navigator.geolocation.getCurrentPosition(
            function (posicao) {
                document.getElementById('formCadastro:geoLat').value = posicao.coords.latitude;
                document.getElementById('formCadastro:geoLon').value = posicao.coords.longitude;
                usarLocalizacaoAtual();
            },
            function () {
                alert('Não foi possível obter sua localização. Verifique a permissão do navegador.');
            },
            {
                enableHighAccuracy: true,
                timeout: 12000,
                maximumAge: 60000
            }
        );
    };

    window.limparLocalizacaoAtual = function () {
        document.getElementById('formCadastro:geoLat').value = '';
        document.getElementById('formCadastro:geoLon').value = '';
    };

    window.abrirTermos = function () {
        document.getElementById('boxTextosTermo').scrollTop = 0;
        PF('btnAceitar').disable();
        PF('dialogTermos').show();
    };

    window.verificarScrollTermos = function () {
        var caixa = document.getElementById('boxTextosTermo');
        if (caixa.scrollTop + caixa.clientHeight >= caixa.scrollHeight - 10) {
            PF('btnAceitar').enable();
        }
    };

    window.confirmarAceite = function () {
        PF('chkTermos').check();
        PF('dialogTermos').hide();
    };
})();
