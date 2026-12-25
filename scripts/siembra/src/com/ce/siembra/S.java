package com.ce.siembra;

import android.app.Activity;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.units.*;
import android.os.*;
import android.util.Log;
import java.time.*;
import java.util.*;

/** Writes invented data in Health Connect, as Samsung Health, RENPHO or Hevy would (by the package it was built with). Emulator only. */
public class S extends Activity {
    static final int DAYS = 125;
    final ZoneId zone = ZoneId.systemDefault();
    final LocalDate today = LocalDate.now();
    final Random random = new Random(11);
    final Metadata meta = new Metadata.Builder().build();
    HealthConnectManager health;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish")) { Log.e("SIEMBRA", "solo en el emulador"); finish(); return; }
        health = getSystemService(HealthConnectManager.class);
        String plan = getIntent().getStringExtra("plan"); if (plan == null) plan = "baja";
        List<Class<? extends Record>> mine = new ArrayList<>();
        List<Record> records = new ArrayList<>();
        String me = getPackageName();
        if (me.contains("renpho")) { mine.add(WeightRecord.class); mine.add(BodyFatRecord.class); weights(records, plan); }
        else if (me.contains("hevy")) { mine.add(ExerciseSessionRecord.class); gym(records); }
        else { mine.add(StepsRecord.class); mine.add(SleepSessionRecord.class); mine.add(HeartRateRecord.class); mine.add(ExerciseSessionRecord.class); mine.add(TotalCaloriesBurnedRecord.class); watch(records); }
        clean(mine, 0, records);
    }

    void clean(List<Class<? extends Record>> types, int i, List<Record> records) {
        if (i == types.size()) { write(records, 0); return; }
        health.deleteRecords(types.get(i), new TimeInstantRangeFilter.Builder().setStartTime(Instant.EPOCH).setEndTime(Instant.now().plusSeconds(86400)).build(), getMainExecutor(), new OutcomeReceiver<Void, HealthConnectException>() {
            public void onResult(Void v) { clean(types, i + 1, records); }
            public void onError(HealthConnectException e) { Log.e("SIEMBRA", "borrar", e); clean(types, i + 1, records); }
        });
    }

    void write(List<Record> all, int from) {
        if (from >= all.size()) { Log.i("SIEMBRA", getPackageName() + " listo: " + all.size()); finish(); return; }
        int to = Math.min(all.size(), from + 400);
        health.insertRecords(all.subList(from, to), getMainExecutor(), new OutcomeReceiver<InsertRecordsResponse, HealthConnectException>() {
            public void onResult(InsertRecordsResponse r) { write(all, to); }
            public void onError(HealthConnectException e) { Log.e("SIEMBRA", "escribir", e); finish(); }
        });
    }

    Instant at(LocalDate day, int hour, int minute) { return day.atTime(hour, minute).atZone(zone).toInstant(); }
    boolean past(Instant t) { return t.isBefore(Instant.now()); }

    void weights(List<Record> out, String plan) {
        for (int i = DAYS; i >= 0; i--) {
            if (i != 0 && random.nextInt(10) < 2) continue;
            double weeks = (DAYS - i) / 7.0, kg;
            switch (plan) {
                case "igual": kg = 84 - Math.min(weeks, 9) * 0.55; break;
                case "sube": kg = 79 + Math.max(0, weeks - 12) * 0.4; break;
                default: kg = 84 - weeks * 0.27;
            }
            if (plan.equals("semana") && i < 6) kg += 0.9;
            kg += (random.nextDouble() - 0.5) * 1.1;
            Instant t = at(today.minusDays(i), 7, 5 + random.nextInt(25));
            if (!past(t)) t = Instant.now().minusSeconds(600);
            out.add(new WeightRecord.Builder(meta, t, Mass.fromGrams(Math.round(kg * 20) / 20.0 * 1000)).build());
            out.add(new BodyFatRecord.Builder(meta, t, Percentage.fromValue(Math.round((kg * 0.42 - 6.5) * 10) / 10.0)).build());
        }
    }

    void gym(List<Record> out) {
        String[][] days = {{"Espalda y bíceps", "Seated Cable Row", "Lat Pulldown", "Bicep Curl (Barbell)"}, {"Pecho y hombros", "Bench Press (Barbell)", "Overhead Press", "Triceps Pushdown"}, {"Pierna", "Squat (Barbell)", "Leg Press", "Plank"}};
        int n = 0;
        for (int i = DAYS; i >= 0; i--) {
            LocalDate day = today.minusDays(i); DayOfWeek w = day.getDayOfWeek();
            if (w != DayOfWeek.MONDAY && w != DayOfWeek.WEDNESDAY && w != DayOfWeek.FRIDAY || random.nextInt(10) < 2) continue;
            String[] plan = days[n++ % 3];
            Instant a = at(day, 18, 10), z = a.plusSeconds(60 * (48 + random.nextInt(20)));
            if (!past(z)) continue;
            StringBuilder notes = new StringBuilder();
            for (int e = 1; e < plan.length; e++) {
                notes.append(plan[e]).append('\n');
                if (plan[e].equals("Plank")) { notes.append("Set 1: 1min 0s\nSet 2: 45s\n\n"); continue; }
                double kg = 20 + e * 7.5 + Math.floor((DAYS - i) / 21.0) * 2.5;
                notes.append("Set 1: ").append(kg / 2).append(" kg x 12 [Warm-up]\n");
                for (int s = 2; s < 5; s++) notes.append("Set ").append(s).append(": ").append(kg).append(" kg x ").append(12 - s).append('\n');
                notes.append('\n');
            }
            out.add(new ExerciseSessionRecord.Builder(meta, a, z, ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING).setTitle(plan[0]).setNotes(notes.toString()).build());
        }
    }

    void watch(List<Record> out) {
        for (int i = DAYS; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            Instant end = i == 0 ? Instant.now().minusSeconds(60) : at(day, 22, 0);
            out.add(new StepsRecord.Builder(meta, at(day, 0, 0), end, 4200 + random.nextInt(6500)).build());
            // The night that ends this day, sometimes in two pieces.
            Instant bed = at(day.minusDays(1), 23, 5 + random.nextInt(50)), up = at(day, 6, 20 + random.nextInt(39));
            if (random.nextInt(12) != 0 || i == 0) { if (random.nextInt(6) == 0) { sleep(out, bed, bed.plusSeconds(3 * 3600)); sleep(out, bed.plusSeconds(3 * 3600 + 1500), up); } else sleep(out, bed, up); }
            if (random.nextInt(9) == 0) sleep(out, at(day, 15, 30), at(day, 16, 20));
            // A pulse every ten minutes.
            for (int h = 0; h < 24; h += 6) {
                List<HeartRateRecord.HeartRateSample> samples = new ArrayList<>();
                Instant a = at(day, h, 0), z = a.plusSeconds(6 * 3600 - 1);
                for (Instant t = a; t.isBefore(z) && past(t); t = t.plusSeconds(600)) samples.add(new HeartRateRecord.HeartRateSample((h == 0 ? 53 : 68) + random.nextInt(h == 0 ? 8 : 35), t));
                if (!samples.isEmpty() && past(z)) out.add(new HeartRateRecord.Builder(meta, a, z, samples).build());
            }
            DayOfWeek w = day.getDayOfWeek();
            Instant walk = i == 0 ? Instant.now().minusSeconds(3 * 3600) : at(day, 17, 0);
            if (i == 0 || random.nextInt(3) == 0) { Instant z = walk.plusSeconds(60 * (20 + random.nextInt(30))); out.add(new ExerciseSessionRecord.Builder(meta, walk, z, ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING).build()); effort(out, walk, z, 105, 4.5); }
            // The watch writes the gym too: Cefit must not count it twice.
            if (w == DayOfWeek.MONDAY && i > 0) effort(out, at(day, 18, 14), at(day, 19, 5), 122, 7);
            if (w == DayOfWeek.SATURDAY && i > 0) effort(out, at(day, 21, 0), at(day, 22, 50), 128, 6);
            if (w == DayOfWeek.MONDAY && i > 0) out.add(new ExerciseSessionRecord.Builder(meta, at(day, 18, 14), at(day, 19, 5), ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING).build());
            if (w == DayOfWeek.SATURDAY && i > 0) out.add(new ExerciseSessionRecord.Builder(meta, at(day, 21, 0), at(day, 22, 50), ExerciseSessionType.EXERCISE_SESSION_TYPE_DANCING).build());
        }
    }

    /** What a watch sees in an exercise: a beat every fifteen seconds, up and down as with sets, and the calories. */
    void effort(List<Record> out, Instant a, Instant z, int middle, double perMinute) {
        List<HeartRateRecord.HeartRateSample> samples = new ArrayList<>();
        long all = Duration.between(a, z).getSeconds();
        for (long s = 0; s < all; s += 15) samples.add(new HeartRateRecord.HeartRateSample((long) (middle - 25 * Math.exp(-s / 240.0) + 18 * Math.sin(s / 95.0) + random.nextInt(8)), a.plusSeconds(s)));
        out.add(new HeartRateRecord.Builder(meta, a, z, samples).build());
        out.add(new TotalCaloriesBurnedRecord.Builder(meta, a, z, Energy.fromCalories(perMinute * all / 60 * 1000)).build());
    }

    void sleep(List<Record> out, Instant a, Instant z) {
        List<SleepSessionRecord.Stage> stages = new ArrayList<>();
        int[] turn = {SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT, SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP, SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT, SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM, SleepSessionRecord.StageType.STAGE_TYPE_AWAKE};
        Instant t = a; int k = 0;
        while (t.isBefore(z)) {
            int minutes = turn[k % 5] == SleepSessionRecord.StageType.STAGE_TYPE_AWAKE ? 2 + random.nextInt(5) : 15 + random.nextInt(25);
            Instant n = t.plusSeconds(60L * minutes); if (n.isAfter(z)) n = z;
            stages.add(new SleepSessionRecord.Stage(t, n, turn[k++ % 5])); t = n;
        }
        out.add(new SleepSessionRecord.Builder(meta, a, z).setStages(stages).build());
    }
}
