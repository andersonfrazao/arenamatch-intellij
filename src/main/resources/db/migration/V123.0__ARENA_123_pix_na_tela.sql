-- ARENA-123: Pix na nossa tela. O código copia e cola e o QR Code (PNG em base64) do Pix gerado no Mercado Pago
-- ficam na cobrança, para a tela mostrar o mesmo código enquanto ele valer. Não são segredo.
ALTER TABLE cobranca ADD COLUMN pix_copia_cola TEXT;
ALTER TABLE cobranca ADD COLUMN pix_qr_base64 TEXT;
