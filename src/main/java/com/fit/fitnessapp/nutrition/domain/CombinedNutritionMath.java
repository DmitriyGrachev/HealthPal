package com.fit.fitnessapp.nutrition.domain;
import com.fit.fitnessapp.nutrition.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
public final class CombinedNutritionMath {
    public static ExternalNutrition.Totals total(NutritionJournal.Day own, List<ExternalNutrition.Entry> external, ExternalNutrition.Selection selection) {
        var mode=selection==null?ExternalNutrition.Mode.NATIVE:selection.mode();
        List<FoodSpec.Macros> lines=new ArrayList<>(); int nativeMeals=0, externalEntries=0;
        if(mode!=ExternalNutrition.Mode.FATSECRET) for(var meal:own.meals()) {
            if(mode==ExternalNutrition.Mode.MIXED && selection.excludedNativeIds().contains(meal.id())) continue;
            nativeMeals++; lines.addAll(meal.lineTotals());
        }
        if(mode!=ExternalNutrition.Mode.NATIVE) for(var entry:external) {
            if(mode==ExternalNutrition.Mode.MIXED && selection.excludedExternalIds().contains(entry.id())) continue;
            externalEntries++; lines.add(entry.macros());
        }
        return new ExternalNutrition.Totals(sum(lines,FoodSpec.Macros::kcal),sum(lines,FoodSpec.Macros::proteinG),sum(lines,FoodSpec.Macros::fatG),sum(lines,FoodSpec.Macros::carbsG),lines.size(),nativeMeals,externalEntries);
    }
    private static NutritionJournal.Nutrient sum(List<FoodSpec.Macros> lines, Function<FoodSpec.Macros,BigDecimal> number) {
        BigDecimal total=BigDecimal.ZERO; int missing=0;
        for(var line:lines) { var value=number.apply(line); if(value==null)missing++;else total=total.add(value); }
        return new NutritionJournal.Nutrient(total,missing);
    }
    private CombinedNutritionMath() {}
}
