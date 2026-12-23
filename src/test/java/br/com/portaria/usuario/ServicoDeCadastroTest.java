package br.com.portaria.usuario;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Os três caminhos do cadastro público. Chamado direto, sem o Spring, o
 * serviço roda na mesma linha de execução, e dá para conferir cada caminho.
 */
class ServicoDeCadastroTest {

    private static final String URL = "http://localhost:8080";

    private RepositorioDeUsuarios usuarios;
    private ServicoDeUsuarios servicoDeUsuarios;
    private ServicoDeRecuperacaoDeSenha confirmacoes;
    private ServicoDeCadastro servico;

    @BeforeEach
    void preparar() {
        usuarios = mock(RepositorioDeUsuarios.class);
        servicoDeUsuarios = mock(ServicoDeUsuarios.class);
        confirmacoes = mock(ServicoDeRecuperacaoDeSenha.class);
        servico = new ServicoDeCadastro(usuarios, servicoDeUsuarios, confirmacoes);
    }

    @Test
    @DisplayName("E-mail novo: conta aguardando confirmação e link para definir a senha")
    void emailNovoCriaContaEMandaLink() {
        when(usuarios.findByEmail("lider@motoclube.com")).thenReturn(Optional.empty());
        Usuario criada = new Usuario("Líder", "lider@motoclube.com", "hash");
        when(servicoDeUsuarios.criarAguardandoConvite("Líder", "lider@motoclube.com")).thenReturn(criada);

        servico.solicitar("Líder ", " Lider@Motoclube.com", URL);

        verify(confirmacoes).confirmarCadastro(criada, URL);
        verify(confirmacoes, never()).avisarContaExistente(any(), anyString());
    }

    @Test
    @DisplayName("E-mail que já entra no sistema: só um aviso, sem conta nova nem token")
    void contaExistenteRecebeAviso() {
        Usuario existente = new Usuario("Ana", "ana@exemplo.com", "hash");
        when(usuarios.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(existente));

        servico.solicitar("Outro Nome", "ana@exemplo.com", URL);

        verify(confirmacoes).avisarContaExistente(existente, URL);
        verify(confirmacoes, never()).confirmarCadastro(any(), anyString());
        verify(servicoDeUsuarios, never()).criarAguardandoConvite(anyString(), anyString());
    }

    @Test
    @DisplayName("Conta nunca confirmada: link novo, sem criar outra conta")
    void contaPendenteRecebeLinkNovo() {
        Usuario pendente = new Usuario("Porteiro", "porteiro@exemplo.com", "hash-aleatorio");
        pendente.aguardarDefinicaoDeAcesso();
        when(usuarios.findByEmail("porteiro@exemplo.com")).thenReturn(Optional.of(pendente));

        servico.solicitar("Porteiro", "porteiro@exemplo.com", URL);

        verify(confirmacoes).confirmarCadastro(pendente, URL);
        verify(servicoDeUsuarios, never()).criarAguardandoConvite(anyString(), anyString());
    }
}
