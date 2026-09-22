package com.fit.fitnessapp.analytics;
import com.fit.fitnessapp.analytics.application.JournalOverviewMath;
import com.fit.fitnessapp.api.journal.JournalOverviewQuery.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class JournalOverviewMathTest {
    @Test void partialDaysAndUnknownNutrientsDoNotDiluteCompleteDayAverages(){
        var none=new Training(0,0,BigDecimal.ZERO,0,0,0,0,1,List.of());
        var training=new Training(1,2,new BigDecimal("80"),1,900,1,0,0,List.of(new Exercise("Жим",2,16,new BigDecimal("80"),1)));
        var partial=new DailyFood(1,1,false,values("100",0,"0",1),Map.of("HEALTHPAL",1));
        var complete=new DailyFood(1,1,true,values("200",0,"10",0),Map.of("USER_FILE",1));
        var empty=new DailyFood(0,0,false,values("0",0,"0",0),Map.of());
        var zero=new DailyFood(0,0,true,values("0",0,"0",0),Map.of());
        var result=JournalOverviewMath.aggregate(List.of(day(1,partial,training),day(2,complete,none),day(3,empty,none),day(4,zero,none)));
        assertThat(result.nutrition().totals().kcal().knownTotal()).isEqualByComparingTo("300");
        assertThat(result.nutrition().totals().proteinG().missingLines()).isOne();
        assertThat(result.nutrition().kcalAverage().value()).isEqualByComparingTo("100");
        assertThat(result.nutrition().kcalAverage().days()).isEqualTo(2);
        assertThat(result.nutrition().recordedDays()).isEqualTo(2);
        assertThat(result.training().knownVolumeKg()).isEqualByComparingTo("80");
        assertThat(result.training().unknownWeightSets()).isOne();
        assertThat(result.training().cardioSeconds()).isEqualTo(900);
        assertThat(JournalOverviewMath.aggregate(List.of(day(1,partial,none))).nutrition().proteinAverage().value()).isNull();
    }
    private Day day(int day,DailyFood food,Training training){return new Day(LocalDate.of(2026,9,day),food,training,List.of());}
    private Nutrients values(String kcal,int unknownKcal,String protein,int unknownProtein){return new Nutrients(new Nutrient(new BigDecimal(kcal),unknownKcal),new Nutrient(new BigDecimal(protein),unknownProtein),new Nutrient(BigDecimal.ZERO,0),new Nutrient(BigDecimal.ZERO,0));}
}
