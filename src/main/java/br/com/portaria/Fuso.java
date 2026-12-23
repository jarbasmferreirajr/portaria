package br.com.portaria;

import java.time.ZoneId;

/**
 * O fuso em que o Portaria marca o tempo.
 *
 * Todo horário do sistema, de inscrição, de check-in e de validade de token, é
 * o horário do lugar onde o evento acontece, não o do servidor. Na máquina de
 * desenvolvimento os dois coincidem e a diferença não aparece. Numa instância
 * EC2 da AWS, que vem configurada em UTC, um LocalDateTime.now() sem fuso
 * passaria a registrar tudo três horas adiantado.
 *
 * Por isso nenhum horário é obtido sem passar por aqui. Antes desta classe, a
 * mesma constante estava repetida em sete lugares, e dois pontos tinham ficado
 * sem ela.
 */
public final class Fuso {

    public static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

    private Fuso() {
    }
}
