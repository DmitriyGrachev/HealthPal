package com.fit.fitnessapp.nutrition.domain;
import com.fit.fitnessapp.nutrition.*;
import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
public final class NutritionJournalCsv {
    public static final String HEADER = "date,source,external_id,meal,name,quantity,unit,basis_quantity,basis_unit,basis_weight_g,unit_weight_g,kcal,protein_g,fat_g,carbs_g,number_source,note";
    public record Parsed(List<NutritionImport.Row> rows, List<NutritionImport.RowError> errors, boolean identified) {}
    public static Parsed parse(String csv) {
        List<NutritionImport.Row> rows = new ArrayList<>();
        List<NutritionImport.RowError> errors = new ArrayList<>();
        if (csv == null || csv.isBlank() || csv.getBytes(StandardCharsets.UTF_8).length > 1_048_576)
            return new Parsed(rows, List.of(new NutritionImport.RowError(1, "Нужен непустой CSV до 1 МБ.")), false);
        List<List<String>> records;
        try { records = records(csv.startsWith("\uFEFF") ? csv.substring(1) : csv); }
        catch (IllegalArgumentException ex) { return new Parsed(rows, List.of(new NutritionImport.RowError(1, "Нарушены кавычки или пределы CSV (200 строк, 17 полей).")), false); }
        if (records.isEmpty() || !records.getFirst().equals(List.of(HEADER.split(","))))
            return new Parsed(rows, List.of(new NutritionImport.RowError(1, "Заголовки должны соответствовать контракту HealthPal CSV v1.")), false);
        Set<String> ids = new HashSet<>(); boolean identified = false, anonymous = false;
        for (int index = 1; index < records.size(); index++) {
            var r = records.get(index); int number = index + 1;
            if (r.size() != 17) { errors.add(new NutritionImport.RowError(number, "Ожидается 17 полей.")); continue; }
            if (!"USER_FILE".equals(r.get(1))) { errors.add(new NutritionImport.RowError(number, "Допустимый источник — USER_FILE; содержимое провайдера сюда не импортируется.")); continue; }
            String id = empty(r.get(2));
            if (id == null) anonymous = true; else {
                identified = true;
                if (id.length() > 128 || !ids.add(id)) { errors.add(new NutritionImport.RowError(number, "Внешний ID должен быть уникальным и не длиннее 128 символов.")); continue; }
            }
            try {
                var spec = new FoodSpec(r.get(4), decimal(r.get(7)), FoodSpec.Unit.valueOf(r.get(8)), decimal(r.get(9)),
                        new FoodSpec.Macros(decimal(r.get(11)), decimal(r.get(12)), decimal(r.get(13)), decimal(r.get(14))), FoodSpec.NumberSource.valueOf(r.get(15)));
                var line = new MealDraft.Line(spec, decimal(r.get(5)), FoodSpec.Unit.valueOf(r.get(6)), decimal(r.get(10)));
                var draft = new MealDraft(LocalDate.parse(r.get(0)), r.get(3), empty(r.get(16)), List.of(line)); draft.validate();
                rows.add(new NutritionImport.Row(number, id, draft, NutritionJournalMath.line(line)));
            } catch (RuntimeException ex) { errors.add(new NutritionImport.RowError(number, "Проверь дату, названия, положительную порцию, единицы и числа с десятичной точкой.")); }
        }
        if (identified && anonymous) errors.add(new NutritionImport.RowError(1, "ID должны быть заполнены у всех строк либо отсутствовать у всех."));
        if (rows.isEmpty() && errors.isEmpty()) errors.add(new NutritionImport.RowError(1, "В файле нет записей."));
        return new Parsed(List.copyOf(rows), List.copyOf(errors), identified);
    }
    private static String empty(String value) { return value.isEmpty() ? null : value; }
    private static BigDecimal decimal(String value) {
        if (value.isEmpty()) return null;
        if (!value.matches("[0-9]+(?:\\.[0-9]{1,3})?")) throw new IllegalArgumentException("Invalid decimal");
        return new BigDecimal(value);
    }
    private static List<List<String>> records(String csv) {
        List<List<String>> rows = new ArrayList<>(); List<String> row = new ArrayList<>(); StringBuilder field = new StringBuilder();
        boolean quoted = false, afterQuote = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else { quoted = false; afterQuote = true; }
                } else field.append(c);
            } else if (c == ',' || c == '\r' || c == '\n') {
                row.add(field.toString()); field.setLength(0); afterQuote = false;
                if (row.size() > 17) throw new IllegalArgumentException();
                if (c != ',') {
                    if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                    if (row.size() != 1 || !row.getFirst().isEmpty()) rows.add(List.copyOf(row));
                    row.clear();
                    if (rows.size() > 201) throw new IllegalArgumentException();
                }
            } else if (afterQuote) throw new IllegalArgumentException();
            else if (c == '"') { if (!field.isEmpty()) throw new IllegalArgumentException(); quoted = true; }
            else field.append(c);
            if (field.length() > 4000) throw new IllegalArgumentException();
        }
        if (quoted) throw new IllegalArgumentException();
        if (!row.isEmpty() || !field.isEmpty() || afterQuote) { row.add(field.toString()); rows.add(List.copyOf(row)); }
        if (rows.size() > 201) throw new IllegalArgumentException();
        return rows;
    }
    private NutritionJournalCsv() {}
}
