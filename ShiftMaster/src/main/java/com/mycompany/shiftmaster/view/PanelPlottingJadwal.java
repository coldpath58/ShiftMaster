package com.mycompany.shiftmaster.view;

import com.mycompany.shiftmaster.util.ShiftPatternGenerator;
import com.mycompany.shiftmaster.util.ShiftPatternGenerator.JadwalDraft;
import com.mycompany.shiftmaster.util.ShiftPatternGenerator.KaryawanInfo;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PanelPlottingJadwal extends JPanel {

    // Komponen Form Plotting
    private JComboBox<String> cbKaryawan;
    private JComboBox<String> cbHari;
    private JComboBox<String> cbShift;
    private JComboBox<String> cbMingguKe;

    // Tombol Aksi
    private JButton btnPlotShift;
    private JButton btnAutoGenerate;
    private JButton btnSimpanDatabase;
    private JButton btnResetPapan;
    private JButton btnRefreshKaryawan;

    // Papan Matriks Jadwal Mingguan (Hari x Shift)
    private JTable tblMatriksJadwal;
    private DefaultTableModel modelMatriks;

    // Cache data karyawan (nama -> jabatan) dan draf jadwal
    private final Map<String, String> jabatanKaryawanMap = new HashMap<>();
    private final List<JadwalDraft> daftarDraftJadwal = new ArrayList<>();

    // Konfigurasi koneksi database MySQL (db_shiftmaster)
    private static final String DB_URL = "jdbc:mysql://localhost:3306/db_shiftmaster?useSSL=false&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "";

    public PanelPlottingJadwal() {
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        initComponents();
        initEventHandlers();
        resetPapanKosong();
        loadDataKaryawanComboBox();
    }

    private void initComponents() {
        // 1. PANEL FORM INPUT PLOTTING
        JPanel panelForm = new JPanel(new GridLayout(2, 4, 10, 10));
        TitledBorder borderForm = BorderFactory.createTitledBorder(
                "Plotting Jadwal Mingguan & Auto-Generate (5 Kerja / 2 Libur - 3 Jabatan/Shift)"
        );
        borderForm.setTitleJustification(TitledBorder.CENTER);
        panelForm.setBorder(borderForm);

        cbKaryawan = new JComboBox<>();
        cbHari = new JComboBox<>(ShiftPatternGenerator.HARI_MINGGU);
        cbShift = new JComboBox<>(ShiftPatternGenerator.SHIFT_HARIAN);
        cbMingguKe = new JComboBox<>(new String[]{
            "Minggu 1 (Rotasi 0)",
            "Minggu 2 (Rotasi 1)",
            "Minggu 3 (Rotasi 2)",
            "Minggu 4 (Rotasi 3)"
        });

        panelForm.add(new JLabel("Pilih Karyawan:"));
        panelForm.add(cbKaryawan);
        panelForm.add(new JLabel("Hari:"));
        panelForm.add(cbHari);

        panelForm.add(new JLabel("Shift:"));
        panelForm.add(cbShift);
        panelForm.add(new JLabel("Pola Rotasi Mingguan:"));
        panelForm.add(cbMingguKe);

        // 2. PANEL TOMBOL AKSI
        JPanel panelTombol = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        btnPlotShift = new JButton("Plot ke Papan");
        btnAutoGenerate = new JButton("Auto-Generate (5-2)");
        btnSimpanDatabase = new JButton("Simpan ke Database");
        btnResetPapan = new JButton("Reset Papan");
        btnRefreshKaryawan = new JButton("Refresh Karyawan");

        panelTombol.add(btnPlotShift);
        panelTombol.add(btnAutoGenerate);
        panelTombol.add(btnSimpanDatabase);
        panelTombol.add(btnResetPapan);
        panelTombol.add(btnRefreshKaryawan);

        JPanel panelAtas = new JPanel(new BorderLayout(5, 5));
        panelAtas.add(panelForm, BorderLayout.CENTER);
        panelAtas.add(panelTombol, BorderLayout.SOUTH);

        // 3. TABEL MATRIKS JADWAL (Baris = Shift, Kolom = Hari)
        String[] kolom = {
            "Shift", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"
        };
        modelMatriks = new DefaultTableModel(kolom, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        tblMatriksJadwal = new JTable(modelMatriks);
        tblMatriksJadwal.setRowHeight(68);
        tblMatriksJadwal.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        centerRenderer.setVerticalAlignment(JLabel.CENTER);

        for (int i = 0; i < tblMatriksJadwal.getColumnCount(); i++) {
            tblMatriksJadwal.getColumnModel().getColumn(i).setCellRenderer(centerRenderer);
        }
        ((DefaultTableCellRenderer) tblMatriksJadwal.getTableHeader().getDefaultRenderer())
                .setHorizontalAlignment(JLabel.CENTER);

        JScrollPane scrollPane = new JScrollPane(tblMatriksJadwal);
        scrollPane.setBorder(BorderFactory.createTitledBorder("Papan Matriks Jadwal Mingguan"));

        add(panelAtas, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
    }

    private void initEventHandlers() {
        btnPlotShift.addActionListener(e -> plotManualKePapan());
        btnAutoGenerate.addActionListener(e -> autoGenerateJadwal52());
        btnSimpanDatabase.addActionListener(e -> simpanDraftKeDatabase());
        btnResetPapan.addActionListener(e -> konfirmasiResetPapan());
        btnRefreshKaryawan.addActionListener(e -> loadDataKaryawanComboBox());
    }

    /**
     * Dipanggil oleh MainApp saat berpindah ke Tab 2 (Plotting Jadwal).
     */
    public void loadDataKaryawanComboBox() {
        muatDaftarKaryawan();
    }

    /**
     * Dipanggil oleh MainApp untuk me-render/memperbarui matriks jadwal.
     */
    public void loadMatriksJadwal() {
        renderMatriksDariDraft();
    }

    /**
     * Mengambil daftar nama dan jabatan karyawan dari tabel `karyawan` di database `db_shiftmaster`.
     */
    private List<KaryawanInfo> ambilDaftarKaryawan() {
        List<KaryawanInfo> hasil = new ArrayList<>();
        jabatanKaryawanMap.clear();

        String sql = "SELECT nama, jabatan FROM karyawan ORDER BY nama ASC";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                String nama = rs.getString("nama");
                String jabatan = rs.getString("jabatan");
                if (nama != null && !nama.trim().isEmpty()) {
                    String namaBersih = nama.trim();
                    String jabatanBersih = (jabatan == null || jabatan.trim().isEmpty())
                            ? "Umum" : jabatan.trim();
                    hasil.add(new KaryawanInfo(namaBersih, jabatanBersih));
                    jabatanKaryawanMap.put(namaBersih, jabatanBersih);
                }
            }
        } catch (SQLException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Gagal memuat data karyawan: " + ex.getMessage(),
                    "Error Database",
                    JOptionPane.ERROR_MESSAGE
            );
        }
        return hasil;
    }

    private void muatDaftarKaryawan() {
        cbKaryawan.removeAllItems();
        List<KaryawanInfo> daftar = ambilDaftarKaryawan();
        for (KaryawanInfo k : daftar) {
            cbKaryawan.addItem(k.getNama());
        }
    }

    /**
     * Mengosongkan papan matriks dan draf jadwal.
     */
    private void resetPapanKosong() {
        daftarDraftJadwal.clear();
        modelMatriks.setRowCount(0);

        for (String shift : ShiftPatternGenerator.SHIFT_HARIAN) {
            Object[] row = new Object[8];
            row[0] = shift;
            for (int col = 1; col < 8; col++) {
                row[col] = "";
            }
            modelMatriks.addRow(row);
        }
    }

    private void konfirmasiResetPapan() {
        int konfirmasi = JOptionPane.showConfirmDialog(
                this,
                "Kosongkan seluruh papan plotting jadwal saat ini?",
                "Konfirmasi Reset Papan",
                JOptionPane.YES_NO_OPTION
        );
        if (konfirmasi == JOptionPane.YES_OPTION) {
            resetPapanKosong();
        }
    }

    /**
     * Menambahkan plotting manual ke papan setelah mengecek bentrok di hari yang sama
     * dan memastikan tidak ada jabatan yang sama pada slot (hari + shift) yang sama.
     */
    private void plotManualKePapan() {
        Object terpilih = cbKaryawan.getSelectedItem();
        if (terpilih == null) {
            JOptionPane.showMessageDialog(
                    this,
                    "Pilih karyawan terlebih dahulu!",
                    "Peringatan",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        String namaKaryawan = terpilih.toString().trim();
        String jabatan = jabatanKaryawanMap.getOrDefault(namaKaryawan, "Umum");
        String hari = cbHari.getSelectedItem().toString();
        String shift = cbShift.getSelectedItem().toString();

        // Cek apakah karyawan sudah memiliki shift lain pada hari yang sama
        if (sudahAdaDiHariYangSama(namaKaryawan, hari)) {
            JOptionPane.showMessageDialog(
                    this,
                    "Bentrok Jadwal! Karyawan \"" + namaKaryawan + "\" sudah terjadwal pada hari " + hari + ".",
                    "Validasi Bentrok",
                    JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        // Cek apakah jabatan yang sama sudah ada pada shift & hari yang sama
        if (sudahAdaJabatanDiSlot(hari, shift, jabatan)) {
            JOptionPane.showMessageDialog(
                    this,
                    "Jabatan Bentrok! Pada hari " + hari + " shift " + shift +
                    " sudah ada karyawan dengan jabatan \"" + jabatan + "\".",
                    "Validasi Jabatan per Shift",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        daftarDraftJadwal.add(new JadwalDraft(hari, shift, namaKaryawan, jabatan));
        loadMatriksJadwal();
    }

    /**
     * Fitur Auto-Generate Jadwal Mingguan dengan pola 5 hari kerja & 2 hari libur
     * serta maksimal 1 orang per jabatan di tiap shift.
     */
    private void autoGenerateJadwal52() {
        List<KaryawanInfo> karyawanAktif = ambilDaftarKaryawan();
        if (karyawanAktif.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Belum ada data karyawan di database untuk di-generate!",
                    "Peringatan",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        int konfirmasi = JOptionPane.showConfirmDialog(
                this,
                "Generate draf jadwal otomatis dengan pola 5 hari kerja & 2 hari libur\n" +
                "(maksimal 1 karyawan per jabatan di tiap shift) untuk " + karyawanAktif.size() + " karyawan?",
                "Konfirmasi Auto-Generate (5-2)",
                JOptionPane.YES_NO_OPTION
        );
        if (konfirmasi != JOptionPane.YES_OPTION) {
            return;
        }

        int offsetMinggu = cbMingguKe.getSelectedIndex();
        List<JadwalDraft> hasilGenerate = ShiftPatternGenerator.generateLimaDuaTigaJabatan(
                karyawanAktif, offsetMinggu
        );

        resetPapanKosong();
        daftarDraftJadwal.addAll(hasilGenerate);
        loadMatriksJadwal();

        JOptionPane.showMessageDialog(
                this,
                "Draf jadwal (pola 5 kerja / 2 libur, 3 jabatan berbeda/shift) berhasil dibuat (" +
                hasilGenerate.size() + " slot).\n" +
                "Klik \"Simpan ke Database\" untuk menyimpan jadwal ke db_shiftmaster.",
                "Auto-Generate Berhasil",
                JOptionPane.INFORMATION_MESSAGE
        );
    }

    private boolean sudahAdaDiHariYangSama(String namaKaryawan, String hari) {
        for (JadwalDraft d : daftarDraftJadwal) {
            if (d.getHari().equalsIgnoreCase(hari) && d.getNamaKaryawan().equalsIgnoreCase(namaKaryawan)) {
                return true;
            }
        }
        return false;
    }

    private boolean sudahAdaJabatanDiSlot(String hari, String shift, String jabatan) {
        for (JadwalDraft d : daftarDraftJadwal) {
            if (d.getHari().equalsIgnoreCase(hari)
                    && d.getShift().equalsIgnoreCase(shift)
                    && d.getJabatan().equalsIgnoreCase(jabatan)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Menampilkan isi daftarDraftJadwal ke tabel matriks (Shift x Hari).
     */
    private void renderMatriksDariDraft() {
        Map<String, Integer> barisShift = new HashMap<>();
        barisShift.put("Pagi", 0);
        barisShift.put("Sore", 1);
        barisShift.put("Malam", 2);

        Map<String, Integer> kolomHari = new HashMap<>();
        for (int i = 0; i < ShiftPatternGenerator.HARI_MINGGU.length; i++) {
            kolomHari.put(ShiftPatternGenerator.HARI_MINGGU[i], i + 1);
        }

        // Bersihkan isi sel (kolom 1..7)
        for (int r = 0; r < modelMatriks.getRowCount(); r++) {
            for (int c = 1; c < modelMatriks.getColumnCount(); c++) {
                modelMatriks.setValueAt("", r, c);
            }
        }

        // Kumpulkan nama + jabatan per sel (hari, shift)
        Map<String, List<String>> selData = new HashMap<>();
        for (JadwalDraft draft : daftarDraftJadwal) {
            String key = draft.getHari() + "|" + draft.getShift();
            String label = draft.getNamaKaryawan() + " (" + draft.getJabatan() + ")";
            selData.computeIfAbsent(key, k -> new ArrayList<>()).add(label);
        }

        for (Map.Entry<String, List<String>> entry : selData.entrySet()) {
            String[] parts = entry.getKey().split("\\|");
            String hari = parts[0];
            String shift = parts[1];

            Integer rowIdx = barisShift.get(shift);
            Integer colIdx = kolomHari.get(hari);

            if (rowIdx != null && colIdx != null) {
                String teksHtml = "<html><center>" + String.join("<br>", entry.getValue()) + "</center></html>";
                modelMatriks.setValueAt(teksHtml, rowIdx, colIdx);
            }
        }
    }

    /**
     * Menyimpan draf jadwal ke tabel `jadwal` pada database `db_shiftmaster`.
     */
    private void simpanDraftKeDatabase() {
        if (daftarDraftJadwal.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Tidak ada draf jadwal di papan untuk disimpan!",
                    "Peringatan",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        String sqlInsert = "INSERT INTO jadwal (nama_karyawan, hari, shift) VALUES (?, ?, ?)";

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sqlInsert)) {
                for (JadwalDraft draft : daftarDraftJadwal) {
                    ps.setString(1, draft.getNamaKaryawan());
                    ps.setString(2, draft.getHari());
                    ps.setString(3, draft.getShift());
                    ps.addBatch();
                }
                ps.executeBatch();
                conn.commit();

                JOptionPane.showMessageDialog(
                        this,
                        "Berhasil menyimpan " + daftarDraftJadwal.size() + " data jadwal ke database!",
                        "Sukses",
                        JOptionPane.INFORMATION_MESSAGE
                );
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "Gagal menyimpan jadwal ke database: " + ex.getMessage(),
                    "Error Database",
                    JOptionPane.ERROR_MESSAGE
            );
            ex.printStackTrace();
        }
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
    }
}