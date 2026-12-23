package br.com.portaria.usuario;

/**
 * O que uma pessoa pode fazer num evento.
 *
 * O papel é do vínculo com o evento, e não da conta: a mesma pessoa pode ser
 * organizadora de um evento e colaboradora de outro.
 */
public enum PapelNaEquipe {

    /** Administra o evento: edita, encerra, exporta inscritos e monta a equipe. */
    ORGANIZADOR,

    /** Trabalha no dia do evento: portaria, entrega de kit, apoio. */
    COLABORADOR
}
