package br.com.arenamatch.controller;

import br.com.arenamatch.service.EventoGatewayService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Webhook do Mercado Pago (público, validado por HMAC no Service). Responde 200 assim que grava o evento. */
@RestController
@RequestMapping("/api/pagamentos/webhooks")
public class WebhookMercadoPagoController {

    private final EventoGatewayService eventoGatewayService;

    public WebhookMercadoPagoController(EventoGatewayService eventoGatewayService) {
        this.eventoGatewayService = eventoGatewayService;
    }

    @PostMapping("/mercadopago")
    public ResponseEntity<Void> receber(@RequestParam Map<String, String> query,
                                        @RequestBody(required = false) String corpo,
                                        @RequestHeader(value = "x-signature", required = false) String assinatura,
                                        @RequestHeader(value = "x-request-id", required = false) String requestId) {
        eventoGatewayService.receber(query, corpo, assinatura, requestId);
        return ResponseEntity.ok().build();
    }
}
