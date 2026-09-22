package com.fit.fitnessapp.routines.adapter.out;
import com.fit.fitnessapp.routines.JournalShortcuts.*;
import com.fit.fitnessapp.routines.application.port.out.ShortcutsRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
@Repository
public class ShortcutsJdbcAdapter implements ShortcutsRepository {
    private final JdbcTemplate jdbc;private static final JsonMapper JSON=JsonMapper.builder().build();
    public ShortcutsJdbcAdapter(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean lock(Long owner,UUID epoch){return !jdbc.queryForList("SELECT id FROM users WHERE id=? AND lifecycle_epoch=? FOR UPDATE",owner,epoch).isEmpty();}
    public List<Template> templates(Long owner){return jdbc.query("SELECT payload::text FROM journal_template WHERE user_id=? ORDER BY updated_at DESC,id LIMIT 100",(r,n)->JSON.readValue(r.getString(1),Template.class),owner);}
    public Optional<Template> template(Long owner,UUID id){return jdbc.query("SELECT payload::text FROM journal_template WHERE user_id=? AND id=?",(r,n)->JSON.readValue(r.getString(1),Template.class),owner,id).stream().findFirst();}
    public void save(Long owner,Template value){jdbc.update("INSERT INTO journal_template(id,user_id,version,payload) VALUES(?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET version=excluded.version,payload=excluded.payload,updated_at=now() WHERE journal_template.user_id=excluded.user_id",value.id(),owner,value.version(),JSON.writeValueAsString(value));}
    public void delete(Long owner,UUID id){jdbc.update("DELETE FROM journal_template WHERE user_id=? AND id=?",owner,id);}
    public List<UUID> favorites(Long owner){return jdbc.queryForList("SELECT food_id FROM journal_favorite_food WHERE user_id=? ORDER BY created_at DESC,food_id LIMIT 100",UUID.class,owner);}
    public void favorite(Long owner,UUID food,boolean selected){if(selected)jdbc.update("INSERT INTO journal_favorite_food(user_id,food_id) VALUES(?,?) ON CONFLICT DO NOTHING",owner,food);else jdbc.update("DELETE FROM journal_favorite_food WHERE user_id=? AND food_id=?",owner,food);}
    public Optional<Saved> prior(Long owner,UUID command){return jdbc.query("SELECT fingerprint,receipt::text FROM journal_shortcut_command WHERE user_id=? AND command_id=?",(r,n)->new Saved(r.getString(1),JSON.readValue(r.getString(2),Receipt.class)),owner,command).stream().findFirst();}
    public void record(Long owner,String fingerprint,Receipt receipt){jdbc.update("INSERT INTO journal_shortcut_command(user_id,command_id,fingerprint,receipt) VALUES(?,?,?,?::jsonb)",owner,receipt.commandId(),fingerprint,JSON.writeValueAsString(receipt));}
}
