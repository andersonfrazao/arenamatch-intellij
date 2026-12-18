package br.com.arenamatch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Link de pagamento vindo do gateway; o front só redireciona para ele. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CheckoutDTO {
    private String url;
    private String referencia;
}
