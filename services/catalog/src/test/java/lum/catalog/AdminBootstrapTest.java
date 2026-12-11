package lum.catalog;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class AdminBootstrapTest {

    private final AccountService accounts = mock(AccountService.class);

    private AdminBootstrap bootstrap(String email, String password) {
        return new AdminBootstrap(accounts, email, password, "Admin");
    }

    @Test
    void sansEmailRienNEstCree() {
        bootstrap("", "").run(null);
        verify(accounts, never()).create(any(), any(), any());
    }

    @Test
    void creeLeCompteAuPremierDemarrageAvecUnEmailNormalise() {
        bootstrap(" Admin@Lum.Local ", "motdepasse-ok").run(null);
        verify(accounts).create("admin@lum.local", "motdepasse-ok", "Admin");
    }

    @Test
    void compteExistantInchange() {
        when(accounts.emailExists("admin@lum.local")).thenReturn(true);
        bootstrap("admin@lum.local", "autre-mot-de-passe").run(null);
        verify(accounts, never()).create(any(), any(), any());
    }

    @Test
    void compteExistantNeDemandePasDeMotDePasseValide() {
        when(accounts.emailExists("admin@lum.local")).thenReturn(true);
        bootstrap("admin@lum.local", "").run(null);
        verify(accounts, never()).create(any(), any(), any());
    }

    @Test
    void motDePasseVideRefuse() {
        assertThrows(IllegalStateException.class, () -> bootstrap("admin@lum.local", "").run(null));
        verify(accounts, never()).create(any(), any(), any());
    }

    @Test
    void motDePasseTropCourtRefuse() {
        assertThrows(IllegalStateException.class, () -> bootstrap("admin@lum.local", "court").run(null));
        verify(accounts, never()).create(any(), any(), any());
    }
}
