package com.mycompany.shiftmaster.util;

import java.util.*;

public class ShiftPatternGenerator {

    public static final String[] HARI_MINGGU = {
        "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"
    };

    public static final String[] SHIFT_HARIAN = {
        "Pagi", "Sore", "Malam"
    };

    public static final int MAX_HARI_KERJA = 5;
    private static final Random RANDOM = new Random();

    public static class KaryawanInfo {
        private final String nama;
        private final String jabatan;

        public KaryawanInfo(String nama, String jabatan) {
            this.nama = nama;
            this.jabatan = jabatan;
        }

        public String getNama() { return nama; }
        public String getJabatan() { return jabatan; }
    }

    public static class JadwalDraft {
        private final String hari;
        private final String shift;
        private final String namaKaryawan;
        private final String jabatan;

        public JadwalDraft(String hari, String shift, String namaKaryawan, String jabatan) {
            this.hari = hari;
            this.shift = shift;
            this.namaKaryawan = namaKaryawan;
            this.jabatan = jabatan;
        }

        public String getHari() { return hari; }
        public String getShift() { return shift; }
        public String getNamaKaryawan() { return namaKaryawan; }
        public String getJabatan() { return jabatan; }
    }

    private static class SlotKey {
        final String hari;
        final String shift;

        SlotKey(String hari, String shift) {
            this.hari = hari;
            this.shift = shift;
        }

        String id() {
            return hari + "|" + shift;
        }
    }

    /**
     * Menghasilkan jadwal mingguan secara random dengan aturan ketat:
     * 1. Maksimal 5 hari kerja per karyawan (tidak pernah lebih dari 5 hari).
     * 2. Maksimal 1 karyawan per jabatan di setiap shift (3 jabatan berbeda di 1 shift).
     * 3. Tidak ada karyawan yang bekerja 2x pada hari yang sama.
     * 4. Memprioritaskan pengisian seluruh hari & shift secara merata selama kuota < 5 hari tersedia.
     */
    public static List<JadwalDraft> generateLimaDuaTigaJabatan(List<KaryawanInfo> daftarKaryawan, int offsetLiburAwal) {
        List<JadwalDraft> hasil = new ArrayList<>();
        if (daftarKaryawan == null || daftarKaryawan.isEmpty()) {
            return hasil;
        }

        Map<String, List<KaryawanInfo>> perJabatan = new LinkedHashMap<>();
        for (KaryawanInfo k : daftarKaryawan) {
            String jab = (k.getJabatan() == null || k.getJabatan().trim().isEmpty())
                    ? "Umum" : k.getJabatan().trim();
            perJabatan.computeIfAbsent(jab, key -> new ArrayList<>()).add(k);
        }
        for (List<KaryawanInfo> listJab : perJabatan.values()) {
            Collections.shuffle(listJab, RANDOM);
        }

        Map<String, Integer> jumlahHariKerja = new HashMap<>();
        Map<String, Set<String>> hariTerpakaiKaryawan = new HashMap<>();
        for (KaryawanInfo k : daftarKaryawan) {
            jumlahHariKerja.put(k.getNama(), 0);
            hariTerpakaiKaryawan.put(k.getNama(), new HashSet<>());
        }

        List<SlotKey> semuaSlot = new ArrayList<>();
        for (String hari : HARI_MINGGU) {
            for (String shift : SHIFT_HARIAN) {
                semuaSlot.add(new SlotKey(hari, shift));
            }
        }
        Collections.shuffle(semuaSlot, RANDOM);

        Map<String, Set<String>> jabatanTerpakaiSlot = new HashMap<>();
        for (SlotKey slot : semuaSlot) {
            jabatanTerpakaiSlot.put(slot.id(), new HashSet<>());
        }

        // FASE 1: Isi seluruh slot hari & shift secara acak selama masih ada kandidat < 5 hari kerja
        for (SlotKey slot : semuaSlot) {
            Set<String> jabatanDiSlot = jabatanTerpakaiSlot.get(slot.id());
            List<String> jabatanAcak = new ArrayList<>(perJabatan.keySet());
            Collections.shuffle(jabatanAcak, RANDOM);

            for (String jabatan : jabatanAcak) {
                if (jabatanDiSlot.contains(jabatan)) {
                    continue;
                }

                KaryawanInfo terpilih = pilihKandidat(
                        perJabatan.get(jabatan),
                        slot.hari,
                        jumlahHariKerja,
                        hariTerpakaiKaryawan
                );

                if (terpilih != null) {
                    tambahPenugasan(hasil, slot, terpilih, jabatan, jabatanDiSlot, jumlahHariKerja, hariTerpakaiKaryawan);
                }
            }
        }

        // FASE 2: Lengkapi sisa kuota hingga maksimal 5 hari kerja pada slot yang belum terisi jabatannya
        boolean adaPerubahan;
        do {
            adaPerubahan = false;
            Collections.shuffle(semuaSlot, RANDOM);

            for (SlotKey slot : semuaSlot) {
                Set<String> jabatanDiSlot = jabatanTerpakaiSlot.get(slot.id());
                List<String> jabatanAcak = new ArrayList<>(perJabatan.keySet());
                Collections.shuffle(jabatanAcak, RANDOM);

                for (String jabatan : jabatanAcak) {
                    if (jabatanDiSlot.contains(jabatan)) {
                        continue;
                    }

                    KaryawanInfo terpilih = pilihKandidat(
                            perJabatan.get(jabatan),
                            slot.hari,
                            jumlahHariKerja,
                            hariTerpakaiKaryawan
                    );

                    if (terpilih != null) {
                        tambahPenugasan(hasil, slot, terpilih, jabatan, jabatanDiSlot, jumlahHariKerja, hariTerpakaiKaryawan);
                        adaPerubahan = true;
                    }
                }
            }
        } while (adaPerubahan);

        hasil.sort((a, b) -> {
            int cmpHari = Integer.compare(indexHari(a.getHari()), indexHari(b.getHari()));
            if (cmpHari != 0) return cmpHari;
            int cmpShift = Integer.compare(indexShift(a.getShift()), indexShift(b.getShift()));
            if (cmpShift != 0) return cmpShift;
            return a.getJabatan().compareToIgnoreCase(b.getJabatan());
        });

        return hasil;
    }

    private static KaryawanInfo pilihKandidat(
            List<KaryawanInfo> kandidatAsli,
            String hari,
            Map<String, Integer> jumlahHariKerja,
            Map<String, Set<String>> hariTerpakaiKaryawan
    ) {
        List<KaryawanInfo> kandidat = new ArrayList<>(kandidatAsli);
        Collections.shuffle(kandidat, RANDOM);

        // Prioritaskan yang paling sedikit hari kerjanya agar distribusi merata
        kandidat.sort(Comparator.comparingInt(k -> jumlahHariKerja.getOrDefault(k.getNama(), 0)));

        for (KaryawanInfo calon : kandidat) {
            int totalKerja = jumlahHariKerja.getOrDefault(calon.getNama(), 0);
            Set<String> hariSudahAda = hariTerpakaiKaryawan.getOrDefault(calon.getNama(), Collections.emptySet());

            if (totalKerja >= MAX_HARI_KERJA) {
                continue;
            }
            if (hariSudahAda.contains(hari)) {
                continue;
            }
            return calon;
        }
        return null;
    }

    private static void tambahPenugasan(
            List<JadwalDraft> hasil,
            SlotKey slot,
            KaryawanInfo terpilih,
            String jabatan,
            Set<String> jabatanDiSlot,
            Map<String, Integer> jumlahHariKerja,
            Map<String, Set<String>> hariTerpakaiKaryawan
    ) {
        hasil.add(new JadwalDraft(slot.hari, slot.shift, terpilih.getNama(), jabatan));
        jabatanDiSlot.add(jabatan);
        jumlahHariKerja.put(terpilih.getNama(), jumlahHariKerja.getOrDefault(terpilih.getNama(), 0) + 1);
        hariTerpakaiKaryawan.get(terpilih.getNama()).add(slot.hari);
    }

    private static int indexHari(String hari) {
        for (int i = 0; i < HARI_MINGGU.length; i++) {
            if (HARI_MINGGU[i].equalsIgnoreCase(hari)) return i;
        }
        return 99;
    }

    private static int indexShift(String shift) {
        for (int i = 0; i < SHIFT_HARIAN.length; i++) {
            if (SHIFT_HARIAN[i].equalsIgnoreCase(shift)) return i;
        }
        return 99;
    }
}