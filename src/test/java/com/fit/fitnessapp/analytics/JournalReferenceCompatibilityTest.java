package com.fit.fitnessapp.analytics;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class JournalReferenceCompatibilityTest {
    @Test void oldFactReferencesKeepTheirSerializedShapeAndOrdering(){
        var json=JsonMapper.builder().build();
        var first=new QuestionContextReference(UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"),UUID.randomUUID(),1L,2,3,"NOW",null,null);
        var second=new QuestionContextReference(UUID.fromString("00000000-0000-0000-0000-000000000001"),UUID.randomUUID(),2L,2,3,"NOW",null,null);
        var value=json.writeValueAsString(first);
        assertThat(value).doesNotContain("\"kind\"","\"fingerprint\"","\"timeZone\"");
        assertThat(json.readTree(value).size()).isEqualTo(8);
        assertThat(json.readValue(value,QuestionContextReference.class)).isEqualTo(first);
        assertThat(QuestionContextReference.canonical(List.of(second,first))).containsExactly(first,second);
    }
}
