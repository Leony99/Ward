package com.leonycosta.ward.crypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

// When Ward starts: every stored secret not yet tied to its place (stored before the contexts, see Encryptor) is
// rewritten with its context, so none can be moved to another project or owner any more. A value already sealed is
// left as is, so after the first start this only reads.
//
//   provider keys   project_provider.credentials   context("provider-key", the project's owner, the provider)
//   alert targets   alert_channel.encrypted_target  context("channel", the project, the channel type)
//
// The contexts here must be the same ones ProjectService, CheckService and ChannelService use (Contexts).
@Component
public class ResealCiphertexts implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ResealCiphertexts.class);

    private final JdbcTemplate jdbc;
    private final Encryptor encryptor;

    public ResealCiphertexts(JdbcTemplate jdbc, Encryptor encryptor) {
        this.jdbc = jdbc;
        this.encryptor = encryptor;
    }

    @Override
    public void run(ApplicationArguments args) {
        int[] resealed = {0};
        jdbc.query("SELECT pp.id, pp.provider, p.owner_id, pp.credentials FROM project_provider pp "
                + "JOIN project p ON p.id = pp.project_id WHERE pp.credentials IS NOT NULL", row -> {
            UUID id = row.getObject("id", UUID.class);
            String context = Contexts.providerKey(row.getObject("owner_id", UUID.class), row.getString("provider"));
            reseal(row.getBytes("credentials"), context, sealed ->
                    jdbc.update("UPDATE project_provider SET credentials = ? WHERE id = ?", sealed, id), resealed);
        });
        jdbc.query("SELECT id, project_id, type, encrypted_target FROM alert_channel WHERE encrypted_target IS NOT NULL", row -> {
            UUID id = row.getObject("id", UUID.class);
            String context = Contexts.channel(row.getObject("project_id", UUID.class), row.getString("type"));
            reseal(row.getBytes("encrypted_target"), context, sealed ->
                    jdbc.update("UPDATE alert_channel SET encrypted_target = ? WHERE id = ?", sealed, id), resealed);
        });
        if (resealed[0] > 0) {
            log.info("Tied {} stored secret(s) to their place", resealed[0]);
        }
    }

    private void reseal(byte[] data, String context, java.util.function.Consumer<byte[]> save, int[] count) {
        if (encryptor.sealed(data, context)) {
            return;
        }
        try {
            save.accept(encryptor.encrypt(encryptor.decrypt(data, context), context));
            count[0]++;
        } catch (IllegalStateException e) {
            // unreadable (another master key, or changed): left as is; using it fails as before
            log.warn("A stored secret could not be read to tie it to its place");
        }
    }
}
