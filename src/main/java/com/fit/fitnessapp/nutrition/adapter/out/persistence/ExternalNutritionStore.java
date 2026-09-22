package com.fit.fitnessapp.nutrition.adapter.out.persistence;

import com.fit.fitnessapp.nutrition.ExternalNutrition.*;
import com.fit.fitnessapp.nutrition.application.port.out.*;
import com.fit.fitnessapp.nutrition.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;

@Component
public class ExternalNutritionStore implements ExternalNutritionState {
    private final JdbcTemplate jdbc;
    private final NutritionJournalRepository owners;
    private final NutritionCommandPort connections;
    private final NutritionUserDataLifecycleParticipant lifecycle;
    public ExternalNutritionStore(JdbcTemplate jdbc, NutritionJournalRepository owners, NutritionCommandPort connections, NutritionUserDataLifecycleParticipant lifecycle) {
        this.jdbc=jdbc;this.owners=owners;this.connections=connections;this.lifecycle=lifecycle;
    }
    private void owner(Long owner,UUID epoch) { if(!owners.lockOwner(owner,epoch))fail("NOT_FOUND"); }
    @Transactional public UUID begin(Long owner,UUID epoch) { owner(owner,epoch);return rotate(owner); }
    private UUID rotate(Long owner) {
        UUID next=UUID.randomUUID();jdbc.update("INSERT INTO nutrition_connector_state(user_id,generation) VALUES(?,?) ON CONFLICT(user_id) DO UPDATE SET generation=EXCLUDED.generation",owner,next);return next;
    }
    @Transactional public void checkAttempt(Long owner,UUID epoch,UUID generation) {
        owner(owner,epoch);
        var current=jdbc.query("SELECT generation FROM nutrition_connector_state WHERE user_id=?",(r,n)->r.getObject(1,UUID.class),owner);
        if(!current.contains(generation))fail("FATSECRET_CONNECTION_CHANGED");
    }
    @Transactional public void complete(Long owner,UUID epoch,UUID generation,FatSecretAuthResult auth) {
        checkAttempt(owner,epoch,generation);
        if(auth==null || !Objects.equals(auth.userId(),owner) || auth.token()==null)fail("FATSECRET_AUTH_EXPIRED");
        connections.saveToken(owner,auth.token());
        jdbc.update("DELETE FROM nutrition_external_selection WHERE user_id=?",owner);
        rotate(owner);
    }
    @Transactional public void disconnect(Long owner,UUID epoch) {
        owner(owner,epoch);rotate(owner);lifecycle.disconnectExternalAccount(owner);
    }
    @Transactional public void checkConnection(Long owner,UUID epoch,UUID connection) {
        owner(owner,epoch);
        if(!connection.equals(connectionEpoch(owner)))fail("FATSECRET_CONNECTION_CHANGED");
    }
    public UUID connectionEpoch(Long owner) { return jdbc.query("SELECT connection_epoch FROM fatsecret_connection WHERE user_id=?",(r,n)->r.getObject(1,UUID.class),owner).stream().findFirst().orElse(null); }
    public Preference preference(Long owner,LocalDate date) {
        return jdbc.query("SELECT version,selection FROM nutrition_external_selection WHERE user_id=? AND day_date=?",(r,n)->new Preference(r.getLong(1),NutritionJournalJson.read(r.getString(2),Selection.class)),owner,date).stream().findFirst().orElse(null);
    }
    @Transactional public Preference save(Long owner,UUID epoch,Selection selection) {
        checkConnection(owner,epoch,selection.connectionEpoch());
        if(owners.day(owner,selection.date()).version()!=selection.nativeVersion())fail("FATSECRET_SELECTION_CHANGED");
        var prior=preference(owner,selection.date()); long version=prior==null?0:prior.version();
        if(prior!=null && prior.selection().equals(selection))return prior;
        if(version!=selection.expectedVersion())fail("VERSION_CONFLICT");
        jdbc.update("""
                INSERT INTO nutrition_external_selection(user_id,day_date,version,connection_epoch,selection) VALUES(?,?,?,?,?::jsonb)
                ON CONFLICT(user_id,day_date) DO UPDATE SET version=EXCLUDED.version,connection_epoch=EXCLUDED.connection_epoch,selection=EXCLUDED.selection
                """,owner,selection.date(),version+1,selection.connectionEpoch(),NutritionJournalJson.write(selection));
        return new Preference(version+1,selection);
    }
    private static void fail(String code) { throw new NutritionJournalFailure(code); }
}
