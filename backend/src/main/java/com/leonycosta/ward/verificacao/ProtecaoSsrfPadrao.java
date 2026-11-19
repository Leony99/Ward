package com.leonycosta.ward.verificacao;

import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;

// SSRF (Server-Side Request Forgery): fazer o servidor chamar um endereço que só ele alcança.
// No Cloud Run, http://169.254.169.254 entrega as credenciais do próprio servidor; outros endereços internos
// podem expor serviços que não deveriam ser vistos de fora. Por isso, antes de chamar um endereço:
//
//   1. só http e https, sem usuário e senha na URL e com um host;
//   2. o nome é resolvido para IPs, e se QUALQUER um deles for interno o endereço é bloqueado
//      (um nome pode apontar para um IP público e um privado ao mesmo tempo).
//
// Um nome que não resolve passa no validar: sem IP não há como chegar a lugar nenhum, e a verificação dá "fora".
//
// Na conexão, o VerificadorHttp usa enderecosPermitidos (resolve + confere) e conecta só nesses IPs: assim um
// domínio não consegue responder um IP público na conferência e um interno na conexão (DNS rebinding).
@Component
public class ProtecaoSsrfPadrao implements ProtecaoSsrf {

    // Quem transforma um nome em IPs. Nos testes é um DNS falso.
    @FunctionalInterface
    public interface Resolvedor {
        InetAddress[] resolver(String host) throws UnknownHostException;
    }

    private final Resolvedor resolvedor;

    public ProtecaoSsrfPadrao() {
        this(InetAddress::getAllByName);
    }

    public ProtecaoSsrfPadrao(Resolvedor resolvedor) {
        this.resolvedor = resolvedor;
    }

    @Override
    public void validar(URI uri) {
        String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!esquema.equals("http") && !esquema.equals("https")) {
            throw new EnderecoBloqueadoException();
        }
        if (uri.getRawUserInfo() != null || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new EnderecoBloqueadoException();
        }
        // IPv6 na URL vem entre colchetes: https://[::1]/
        String host = uri.getHost().replace("[", "").replace("]", "");
        try {
            enderecosPermitidos(host);
        } catch (UnknownHostException e) {
            // sem IP não há como chegar a lugar nenhum: a verificação dá "host não encontrado" sozinha
        }
    }

    // Resolve e confere numa operação só. O VerificadorHttp conecta exatamente nestes IPs (sem uma segunda
    // consulta ao DNS), então um domínio não consegue trocar para um IP interno entre a conferência e a conexão.
    @Override
    public InetAddress[] enderecosPermitidos(String host) throws UnknownHostException {
        InetAddress[] ips = resolvedor.resolver(host);
        if (ips.length == 0 || Arrays.stream(ips).anyMatch(ProtecaoSsrfPadrao::interno)) {
            throw new EnderecoBloqueadoException();
        }
        return ips;
    }

    // IPv4 escrito dentro de IPv6 (ex.: ::ffff:10.0.0.1) o Java já entrega como IPv4.
    static boolean interno(InetAddress ip) {
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) {
            return true;
        }
        byte[] b = ip.getAddress();
        if (ip instanceof Inet6Address) {
            int primeiro = b[0] & 0xff;
            // fc00::/7: rede privada do IPv6 (Unique Local Address)
            if ((primeiro & 0xfe) == 0xfc) {
                return true;
            }
            // 64:ff9b::/96: tradução para IPv4 (NAT64). Confere o IPv4 que vai dentro.
            if (b[0] == 0 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
                return ipv4Interno(Arrays.copyOfRange(b, 12, 16));
            }
            return false;
        }
        return ipv4Interno(b);
    }

    // Faixas do IPv4 que não são da internet pública e que o Java não cobre nos métodos acima.
    private static boolean ipv4Interno(byte[] b) {
        int a = b[0] & 0xff;
        int s = b[1] & 0xff;
        return a == 0                                   // 0.0.0.0/8: "esta rede"
                || a == 10 || a == 127                  // privada e loopback
                || (a == 100 && s >= 64 && s <= 127)    // 100.64.0.0/10: CGNAT (rede da operadora)
                || (a == 169 && s == 254)               // link-local, inclui o 169.254.169.254
                || (a == 172 && s >= 16 && s <= 31)     // privada
                || (a == 192 && s == 168)               // privada
                || (a == 198 && (s == 18 || s == 19))   // 198.18.0.0/15: testes de rede
                || a >= 224;                            // multicast, reservada (240/4) e broadcast
    }
}
