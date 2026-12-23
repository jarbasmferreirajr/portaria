package br.com.portaria;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * O que foi pedido não existe: evento, inscrição ou código.
 *
 * Responde 404 por conta própria, pela anotação abaixo. Antes desta classe, os
 * serviços lançavam IllegalArgumentException, e um link de inscrição digitado
 * errado ou um evento apagado chegavam ao participante como erro 500, como se
 * o sistema tivesse quebrado.
 *
 * A mensagem fica no log e não vai para a tela: a página de erro mostra apenas
 * um texto genérico, sem repetir o que foi digitado na URL.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class NaoEncontrado extends RuntimeException {

    public NaoEncontrado(String mensagem) {
        super(mensagem);
    }
}
