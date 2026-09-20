package com.fit.fitnessapp.nutrition.adapter.out.persistence;
import com.fit.fitnessapp.nutrition.query.LegacyProfileQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
@Repository
public class LegacyProfileJdbcAdapter implements LegacyProfileQuery {
    private final JdbcTemplate jdbc;
    public LegacyProfileJdbcAdapter(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Optional<Profile> read(Long owner) {
        return jdbc.query("SELECT height_cm,last_weight_kg,last_weight_date_int,age,gender,primary_goal FROM profile WHERE user_id=?",
                (rs,n)->new Profile(rs.getObject(1,Double.class),rs.getObject(2,Double.class),
                        rs.getObject(3,Integer.class)==null?null:LocalDate.ofEpochDay(rs.getInt(3)),rs.getObject(4,Integer.class),
                        rs.getString(5),rs.getString(6),"LEGACY_PROFILE","UNKNOWN"),owner).stream().findFirst();
    }
}
