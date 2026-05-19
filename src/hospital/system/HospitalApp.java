package hospital.system;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.scene.text.Font;
import javafx.stage.Stage;

import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * HospitalApp.java
 * Single-file JavaFX + SQLite hospital system (unified patients table).
 *
 * Requirements:
 *  - Java 11+ (or newer)
 *  - JavaFX SDK on module-path when running: add javafx.controls,javafx.fxml
 *  - sqlite-jdbc on classpath if you want DB persistence in runtime (recommended)
 *
 * This file auto-creates the database tables if missing.
 */
public class HospitalApp extends Application {

    // ---------- DB ----------
    private static final String DB_URL = "jdbc:sqlite:hospital.db";
    private Connection conn;

    // ---------- Auth state ----------
    private String currentUser = "";
    private String currentRole = "";

    // ---------- Startup DB ----------
    private void openConn() throws SQLException {
        conn = DriverManager.getConnection(DB_URL);
    }

    private void closeConn() {
        try { if (conn != null) conn.close(); } catch (Exception ignored) {}
    }

    private void initDb() throws SQLException {
        Statement st = conn.createStatement();
        st.execute("PRAGMA foreign_keys = ON");

        // Unified patients table (department column distinguishes ICU/ER/etc.)
        st.execute("CREATE TABLE IF NOT EXISTS patients(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, dob TEXT, national_id TEXT, phone TEXT, address TEXT, " +
                "department TEXT, admitted_at TEXT, discharged_at TEXT, notes TEXT, insurance TEXT)");

        st.execute("CREATE TABLE IF NOT EXISTS doctors(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, specialty TEXT, phone TEXT)");
        st.execute("CREATE TABLE IF NOT EXISTS appointments(id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id INTEGER, doctor_id INTEGER, datetime TEXT, status TEXT, FOREIGN KEY(patient_id) REFERENCES patients(id), FOREIGN KEY(doctor_id) REFERENCES doctors(id))");
        st.execute("CREATE TABLE IF NOT EXISTS pharmacy(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, qty INTEGER, price REAL, batch TEXT, expiry TEXT)");
        st.execute("CREATE TABLE IF NOT EXISTS labs(id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id INTEGER, test_name TEXT, datetime TEXT, result TEXT, FOREIGN KEY(patient_id) REFERENCES patients(id))");
        st.execute("CREATE TABLE IF NOT EXISTS bills(id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id INTEGER, amount REAL, details TEXT, datetime TEXT, insurance_claim TEXT, FOREIGN KEY(patient_id) REFERENCES patients(id))");
        st.execute("CREATE TABLE IF NOT EXISTS inpatient(id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id INTEGER, bed TEXT, ward TEXT, notes TEXT, admitted_at TEXT, discharged_at TEXT)");
        st.execute("CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE, password TEXT, role TEXT, linked_doctor_id INTEGER)");

        // ensure default admin
        PreparedStatement ps = conn.prepareStatement("SELECT id FROM users WHERE username=?");
        ps.setString(1, "admin");
        ResultSet rs = ps.executeQuery();
        boolean have = rs.next();
        rs.close(); ps.close();
        if (!have) {
            PreparedStatement ins = conn.prepareStatement("INSERT INTO users(username,password,role) VALUES(?,?,?)");
            ins.setString(1, "admin"); ins.setString(2, "admin"); ins.setString(3, "admin");
            ins.executeUpdate(); ins.close();
            System.out.println("Default admin created: admin / admin (demo plaintext)");
        }
        st.close();
    }

    // ---------- JavaFX Scenes ----------
    private Stage primary;

    @Override
    public void start(Stage stage) {
        primary = stage;
        try {
            openConn();
            initDb();
        } catch (SQLException e) {
            e.printStackTrace();
            showError("DB init failed: " + e.getMessage());
            Platform.exit();
            return;
        }

        primary.setTitle("Hospital System");
        primary.setScene(loginScene());
        primary.show();
    }

    private Scene loginScene() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(20));
        root.setAlignment(Pos.CENTER);

        Label title = new Label("Hospital System — Login");
        title.setFont(Font.font(18));
        title.setStyle("-fx-text-fill: black;");

        TextField usernameField = new TextField();
        usernameField.setPromptText("username");
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("password");

        Label msg = new Label();
        msg.setStyle("-fx-text-fill: red;");

        Button loginBtn = new Button("Login");
        Button exitBtn = new Button("Exit");
        HBox hb = new HBox(10, loginBtn, exitBtn);
        hb.setAlignment(Pos.CENTER);

        loginBtn.setOnAction(e -> {
            String u = usernameField.getText().trim();
            String p = passwordField.getText();
            if (u.isEmpty() || p.isEmpty()) { msg.setText("Enter credentials"); return; }
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT password,role FROM users WHERE username=?");
                ps.setString(1, u);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    String stored = rs.getString(1);
                    String role = rs.getString(2);
                    if (p.equals(stored)) { // demo plaintext compare
                        currentUser = u; currentRole = role;
                        primary.setScene(mainScene());
                    } else msg.setText("Invalid username/password");
                } else msg.setText("Invalid username/password");
                rs.close(); ps.close();
            } catch (Exception ex) { ex.printStackTrace(); msg.setText("Login error"); }
        });

        exitBtn.setOnAction(e -> { closeConn(); Platform.exit(); });

        root.getChildren().addAll(title, usernameField, passwordField, hb, msg);
        root.setStyle("-fx-font-size: 13px; -fx-text-fill: black;");
        return new Scene(root, 420, 260);
    }

    private Scene mainScene() {
        BorderPane root = new BorderPane();
        TabPane tabs = new TabPane();

        Tab tPatients = new Tab("Patients", patientsPane());
        Tab tICU = new Tab("ICU", deptPane("ICU"));
        Tab tER = new Tab("ER", deptPane("ER"));
        Tab tNICU = new Tab("NICU", deptPane("NICU"));
        Tab tPharm = new Tab("Pharmacy", pharmacyPane());
        Tab tBills = new Tab("Bills", billsPane());
        Tab tDoctors = new Tab("Doctors", doctorsPane());
        Tab tAppts = new Tab("Appointments", appointmentsPane());
        Tab tLabs = new Tab("Lab", labPane());
        Tab tInpatient = new Tab("Inpatient", inpatientPane());
        Tab tClinics = new Tab("Clinics", clinicsPane());
        Tab tOps = new Tab("Operations", operationsPane());
        Tab tERPlace = new Tab("Emergency", deptPane("ER")); // re-use ER dept pane
        Tab tHR = new Tab("HR", hrPane());
        Tab tUsers = new Tab("Users", usersPane());

        tabs.getTabs().addAll(tPatients, tICU, tER, tNICU, tPharm, tBills, tDoctors, tAppts, tLabs, tInpatient, tClinics, tOps, tERPlace, tHR);
        if ("admin".equals(currentRole)) tabs.getTabs().add(tUsers);

        // role-based hiding example
        if (!"admin".equals(currentRole)) {
            Set<String> allowedTabs = switch (currentRole) {
                case "receptionist" -> Set.of("Patients", "Appointments");
                case "doctor" -> Set.of("Patients", "Appointments", "Lab");
                case "pharmacist" -> Set.of("Pharmacy");
                case "accountant" -> Set.of("Bills");
                case "lab" -> Set.of("Lab");
                case "nurse" -> Set.of("Inpatient", "ICU", "NICU");
                default -> Set.of("Patients");
            };
            tabs.getTabs().removeIf(tab -> !allowedTabs.contains(tab.getText()));
        }

        HBox top = new HBox(10); top.setPadding(new Insets(8));
        Label logged = new Label("User: " + (currentUser.isEmpty() ? "guest" : currentUser) + " (" + (currentRole.isEmpty()? "none": currentRole) + ")");
        logged.setStyle("-fx-text-fill: black;");
        Button logout = new Button("Logout");
        Button exit = new Button("Exit");
        logout.setOnAction(e -> { currentUser=""; currentRole=""; primary.setScene(loginScene()); });
        exit.setOnAction(e -> { closeConn(); Platform.exit(); });
        top.getChildren().addAll(logged, logout, exit);

        root.setTop(top);
        root.setCenter(tabs);
        root.setStyle("-fx-font-size: 13px; -fx-text-fill: black; -fx-background-color: whitesmoke;");
        return new Scene(root, 1100, 700);
    }

    // ---------- Patients Pane (full CRUD + dept assignment) ----------
    private Node patientsPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Patients"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        HBox top = new HBox(8);
        TextField search = new TextField(); search.setPromptText("Search by name / national id / id");
        Button btnSearch = new Button("Search"), btnRefresh = new Button("Refresh");
        top.getChildren().addAll(search, btnSearch, btnRefresh);

        TableView<PatientRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<PatientRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id")); idC.setMaxWidth(80);
        TableColumn<PatientRow,String> nameC = new TableColumn<>("Name"); nameC.setCellValueFactory(new PropertyValueFactory<>("name"));
        TableColumn<PatientRow,String> dobC = new TableColumn<>("DOB"); dobC.setCellValueFactory(new PropertyValueFactory<>("dob"));
        TableColumn<PatientRow,String> nidC = new TableColumn<>("National ID"); nidC.setCellValueFactory(new PropertyValueFactory<>("nationalId"));
        TableColumn<PatientRow,String> phoneC = new TableColumn<>("Phone"); phoneC.setCellValueFactory(new PropertyValueFactory<>("phone"));
        TableColumn<PatientRow,String> deptC = new TableColumn<>("Department"); deptC.setCellValueFactory(new PropertyValueFactory<>("department"));
        TableColumn<PatientRow,String> admittedC = new TableColumn<>("Admitted At"); admittedC.setCellValueFactory(new PropertyValueFactory<>("admittedAt"));
        TableColumn<PatientRow,String> notesC = new TableColumn<>("Notes"); notesC.setCellValueFactory(new PropertyValueFactory<>("notes"));
        TableColumn<PatientRow,String> insC = new TableColumn<>("Insurance"); insC.setCellValueFactory(new PropertyValueFactory<>("insurance"));

        table.getColumns().addAll(idC,nameC,dobC,nidC,phoneC,deptC,admittedC,notesC,insC);

        ObservableList<PatientRow> data = FXCollections.observableArrayList();
        refreshPatients(data);
        table.setItems(data);

        TextField nameF = new TextField(); nameF.setPromptText("Name");
        TextField dobF = new TextField(); dobF.setPromptText("YYYY-MM-DD");
        TextField nidF = new TextField(); nidF.setPromptText("National ID");
        TextField phoneF = new TextField(); phoneF.setPromptText("Phone");
        TextField addrF = new TextField(); addrF.setPromptText("Address");
        ComboBox<String> deptBox = new ComboBox<>(); deptBox.getItems().addAll("None","ICU","ER","NICU","Inpatient","Pharmacy","Clinics");
        TextField notesF = new TextField(); notesF.setPromptText("Notes");
        TextField insF = new TextField(); insF.setPromptText("Insurance");
        Button add = new Button("Add"), update = new Button("Update"), del = new Button("Delete"), admit = new Button("Admit"), discharge = new Button("Discharge");

        add.setOnAction(e -> {
            if (!allowed("patients:create")) { showError("No permission"); return; }
            try {
                PreparedStatement ps = conn.prepareStatement("INSERT INTO patients(name,dob,national_id,phone,address,department,admitted_at,notes,insurance) VALUES(?,?,?,?,?,?,?,?,?)");
                ps.setString(1, nameF.getText().trim());
                ps.setString(2, dobF.getText().trim());
                ps.setString(3, nidF.getText().trim());
                ps.setString(4, phoneF.getText().trim());
                ps.setString(5, addrF.getText().trim());
                String d = deptBox.getValue()==null ? "None" : deptBox.getValue();
                ps.setString(6, d);
                ps.setString(7, d.equals("None") ? "" : LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                ps.setString(8, notesF.getText().trim());
                ps.setString(9, insF.getText().trim());
                ps.executeUpdate(); ps.close();
                refreshPatients(data);
                nameF.clear(); dobF.clear(); nidF.clear(); phoneF.clear(); addrF.clear(); notesF.clear(); insF.clear(); deptBox.setValue(null);
            } catch (Exception ex) { ex.printStackTrace(); showError("Add patient failed"); }
        });

        update.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            if (!allowed("patients:update")) { showError("No permission"); return; }
            try {
                PreparedStatement ps = conn.prepareStatement("UPDATE patients SET name=?,dob=?,national_id=?,phone=?,address=?,department=?,notes=?,insurance=? WHERE id=?");
                ps.setString(1, nameF.getText().trim());
                ps.setString(2, dobF.getText().trim());
                ps.setString(3, nidF.getText().trim());
                ps.setString(4, phoneF.getText().trim());
                ps.setString(5, addrF.getText().trim());
                ps.setString(6, deptBox.getValue()==null ? "" : deptBox.getValue());
                ps.setString(7, notesF.getText().trim());
                ps.setString(8, insF.getText().trim());
                ps.setInt(9, sel.getId());
                ps.executeUpdate(); ps.close(); refreshPatients(data);
            } catch (Exception ex) { ex.printStackTrace(); showError("Update failed"); }
        });

        del.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            if (!allowed("patients:delete")) { showError("No permission"); return; }
            try { PreparedStatement ps = conn.prepareStatement("DELETE FROM patients WHERE id=?"); ps.setInt(1, sel.getId()); ps.executeUpdate(); ps.close(); refreshPatients(data); } catch (Exception ex) { ex.printStackTrace(); showError("Delete failed"); }
        });

        admit.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE patients SET admitted_at=?, department=? WHERE id=?"); ps.setString(1, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.setString(2, deptBox.getValue()==null ? "Inpatient" : deptBox.getValue()); ps.setInt(3, sel.getId()); ps.executeUpdate(); ps.close(); refreshPatients(data); } catch (Exception ex) { ex.printStackTrace(); showError("Admit failed"); }
        });

        discharge.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE patients SET discharged_at=?, department=? WHERE id=?"); ps.setString(1, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.setString(2, "None"); ps.setInt(3, sel.getId()); ps.executeUpdate(); ps.close(); refreshPatients(data); } catch (Exception ex) { ex.printStackTrace(); showError("Discharge failed"); }
        });

        table.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == null) return;
            nameF.setText(n.getName());
            dobF.setText(n.getDob());
            nidF.setText(n.getNationalId());
            phoneF.setText(n.getPhone());
            addrF.setText(n.getAddress());
            deptBox.setValue(n.getDepartment());
            notesF.setText(n.getNotes());
            insF.setText(n.getInsurance());
        });

        btnRefresh.setOnAction(e -> refreshPatients(data));
        btnSearch.setOnAction(e -> {
            String q = search.getText().trim();
            if (q.isEmpty()) { refreshPatients(data); return; }
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT id,name,dob,national_id,phone,address,department,admitted_at,notes,insurance FROM patients WHERE name LIKE ? OR national_id LIKE ? OR id LIKE ?");
                String p = "%" + q + "%"; ps.setString(1, p); ps.setString(2, p); ps.setString(3, p);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new PatientRow(rs.getInt("id"), rs.getString("name"), rs.getString("dob"), rs.getString("national_id"), rs.getString("phone"), rs.getString("address"), rs.getString("department"), rs.getString("admitted_at"), rs.getString("notes"), rs.getString("insurance")));
                rs.close(); ps.close();
            } catch (Exception ex) { ex.printStackTrace(); showError("Search failed"); }
        });

        HBox form = new HBox(8, nameF, dobF, nidF, phoneF, addrF, deptBox, insF, notesF);
        HBox ops = new HBox(8, add, update, del, admit, discharge);
        form.setAlignment(Pos.CENTER_LEFT); ops.setAlignment(Pos.CENTER_LEFT);

        box.getChildren().addAll(title, top, table, form, ops);
        return box;
    }

    // ---------- Department pane (filter by department) ----------
    private Node deptPane(String department) {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label(department + " — Patients"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<PatientRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<PatientRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id")); idC.setMaxWidth(80);
        TableColumn<PatientRow,String> nameC = new TableColumn<>("Name"); nameC.setCellValueFactory(new PropertyValueFactory<>("name"));
        TableColumn<PatientRow,String> phoneC = new TableColumn<>("Phone"); phoneC.setCellValueFactory(new PropertyValueFactory<>("phone"));
        TableColumn<PatientRow,String> admittedC = new TableColumn<>("Admitted At"); admittedC.setCellValueFactory(new PropertyValueFactory<>("admittedAt"));
        TableColumn<PatientRow,String> notesC = new TableColumn<>("Notes"); notesC.setCellValueFactory(new PropertyValueFactory<>("notes"));
        table.getColumns().addAll(idC, nameC, phoneC, admittedC, notesC);

        ObservableList<PatientRow> data = FXCollections.observableArrayList();
        refreshPatientsForDepartment(data, department);
        table.setItems(data);

        Button refresh = new Button("Refresh");
        Button transfer = new Button("Transfer");
        Button toInpatient = new Button("Move to Inpatient");
        Button addNew = new Button("Add new patient");

        refresh.setOnAction(e -> refreshPatientsForDepartment(data, department));
        transfer.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            TextInputDialog d = new TextInputDialog(sel.getDepartment());
            d.setHeaderText("Transfer to department:");
            Optional<String> res = d.showAndWait();
            res.ifPresent(tgt -> {
                try { PreparedStatement ps = conn.prepareStatement("UPDATE patients SET department=? WHERE id=?"); ps.setString(1, tgt.trim()); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close(); refreshPatientsForDepartment(data, department); } catch (Exception ex) { ex.printStackTrace(); showError("Transfer failed"); }
            });
        });

        toInpatient.setOnAction(e -> {
            PatientRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE patients SET department=? WHERE id=?"); ps.setString(1,"Inpatient"); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close(); refreshPatientsForDepartment(data, department); } catch (Exception ex) { ex.printStackTrace(); showError("Move failed"); }
        });

        addNew.setOnAction(e -> {
            Dialog<ButtonType> dlg = new Dialog<>(); dlg.setTitle("Add patient to " + department);
            GridPane gp = new GridPane(); gp.setHgap(8); gp.setVgap(8);
            TextField name = new TextField(), phone = new TextField(), nid = new TextField(), notes = new TextField();
            gp.addRow(0, new Label("Name"), name);
            gp.addRow(1, new Label("Phone"), phone);
            gp.addRow(2, new Label("National ID"), nid);
            gp.addRow(3, new Label("Notes"), notes);
            dlg.getDialogPane().setContent(gp);
            dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
            Optional<ButtonType> res = dlg.showAndWait();
            if (res.isPresent() && res.get()==ButtonType.OK) {
                try { PreparedStatement ps = conn.prepareStatement("INSERT INTO patients(name,phone,national_id,department,admitted_at,notes) VALUES(?,?,?,?,?,?)"); ps.setString(1,name.getText().trim()); ps.setString(2,phone.getText().trim()); ps.setString(3,nid.getText().trim()); ps.setString(4,department); ps.setString(5,LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.setString(6,notes.getText().trim()); ps.executeUpdate(); ps.close(); refreshPatientsForDepartment(data, department); } catch (Exception ex) { ex.printStackTrace(); showError("Add failed"); }
            }
        });

        HBox ops = new HBox(8, refresh, transfer, toInpatient, addNew);
        ops.setAlignment(Pos.CENTER_LEFT);

        box.getChildren().addAll(title, table, ops);
        return box;
    }

    // ---------- Pharmacy ----------
    private Node pharmacyPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Pharmacy"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<PharmRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<PharmRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id")); idC.setMaxWidth(70);
        TableColumn<PharmRow,String> nameC = new TableColumn<>("Name"); nameC.setCellValueFactory(new PropertyValueFactory<>("name"));
        TableColumn<PharmRow,Integer> qtyC = new TableColumn<>("Qty"); qtyC.setCellValueFactory(new PropertyValueFactory<>("qty"));
        TableColumn<PharmRow,Double> priceC = new TableColumn<>("Price"); priceC.setCellValueFactory(new PropertyValueFactory<>("price"));
        TableColumn<PharmRow,String> batchC = new TableColumn<>("Batch"); batchC.setCellValueFactory(new PropertyValueFactory<>("batch"));
        TableColumn<PharmRow,String> expC = new TableColumn<>("Expiry"); expC.setCellValueFactory(new PropertyValueFactory<>("expiry"));
        table.getColumns().addAll(idC, nameC, qtyC, priceC, batchC, expC);

        ObservableList<PharmRow> data = FXCollections.observableArrayList();
        refreshPharmacy(data);
        table.setItems(data);

        TextField nameF = new TextField(); nameF.setPromptText("Medicine");
        TextField qtyF = new TextField(); qtyF.setPromptText("Qty");
        TextField priceF = new TextField(); priceF.setPromptText("Price");
        TextField batchF = new TextField(); batchF.setPromptText("Batch");
        TextField expF = new TextField(); expF.setPromptText("YYYY-MM-DD");

        Button add = new Button("Add"), update = new Button("Update"), dispense = new Button("Dispense"), refresh = new Button("Refresh");

        add.setOnAction(e -> {
            if (!allowed("pharmacy:manage")) { showError("No permission"); return; }
            try {
                PreparedStatement ps = conn.prepareStatement("INSERT INTO pharmacy(name,qty,price,batch,expiry) VALUES(?,?,?,?,?)");
                ps.setString(1, nameF.getText().trim()); ps.setInt(2, Integer.parseInt(qtyF.getText().trim())); ps.setDouble(3, Double.parseDouble(priceF.getText().trim())); ps.setString(4, batchF.getText().trim()); ps.setString(5, expF.getText().trim());
                ps.executeUpdate(); ps.close(); refreshPharmacy(data);
                nameF.clear(); qtyF.clear(); priceF.clear(); batchF.clear(); expF.clear();
            } catch (Exception ex) { ex.printStackTrace(); showError("Add failed"); }
        });

        update.setOnAction(e -> {
            PharmRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            if (!allowed("pharmacy:update")) { showError("No permission"); return; }
            try {
                PreparedStatement ps = conn.prepareStatement("UPDATE pharmacy SET name=?,qty=?,price=?,batch=?,expiry=? WHERE id=?");
                ps.setString(1, nameF.getText().trim()); ps.setInt(2, Integer.parseInt(qtyF.getText().trim())); ps.setDouble(3, Double.parseDouble(priceF.getText().trim())); ps.setString(4, batchF.getText().trim()); ps.setString(5, expF.getText().trim()); ps.setInt(6, sel.getId());
                ps.executeUpdate(); ps.close(); refreshPharmacy(data);
            } catch (Exception ex) { ex.printStackTrace(); showError("Update failed"); }
        });

        dispense.setOnAction(e -> {
            PharmRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) { showError("Select medicine"); return; }
            List<Integer> pids = getAllPatientIds(); if (pids.isEmpty()) { showError("No patients present"); return; }
            ChoiceDialog<Integer> pd = new ChoiceDialog<>(pids.get(0), pids);
            pd.setHeaderText("Select Patient ID");
            Optional<Integer> pres = pd.showAndWait();
            pres.ifPresent(pid -> {
                TextInputDialog qd = new TextInputDialog("1");
                qd.setHeaderText("Quantity to dispense (available " + sel.getQty() + ")");
                Optional<String> qres = qd.showAndWait();
                qres.ifPresent(qs -> {
                    try {
                        int q = Integer.parseInt(qs);
                        if (q <= 0 || q > sel.getQty()) { showError("Invalid quantity"); return; }
                        PreparedStatement ps = conn.prepareStatement("UPDATE pharmacy SET qty = qty - ? WHERE id = ?");
                        ps.setInt(1, q); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close();
                        PreparedStatement pb = conn.prepareStatement("INSERT INTO bills(patient_id,amount,details,datetime,insurance_claim) VALUES(?,?,?,?,?)");
                        pb.setInt(1, pid); pb.setDouble(2, q * sel.getPrice()); pb.setString(3, "Pharmacy sale: " + sel.getName()); pb.setString(4, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); pb.setString(5, ""); pb.executeUpdate(); pb.close();
                        refreshPharmacy(data); showInfo("Dispensed and billed.");
                    } catch (Exception ex) { ex.printStackTrace(); showError("Dispense failed"); }
                });
            });
        });

        refresh.setOnAction(e -> refreshPharmacy(data));

        HBox form = new HBox(8, nameF, qtyF, priceF, batchF, expF, add, update, dispense, refresh);
        form.setAlignment(Pos.CENTER_LEFT);

        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Bills Pane ----------
    private Node billsPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Bills"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<BillRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<BillRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<BillRow,String> patC = new TableColumn<>("Patient"); patC.setCellValueFactory(new PropertyValueFactory<>("patient"));
        TableColumn<BillRow,Double> amtC = new TableColumn<>("Amount"); amtC.setCellValueFactory(new PropertyValueFactory<>("amount"));
        TableColumn<BillRow,String> detC = new TableColumn<>("Details"); detC.setCellValueFactory(new PropertyValueFactory<>("details"));
        table.getColumns().addAll(idC, patC, amtC, detC);

        ObservableList<BillRow> data = FXCollections.observableArrayList();
        refreshBills(data);
        table.setItems(data);

        Button refresh = new Button("Refresh"); refresh.setOnAction(e -> refreshBills(data));
        box.getChildren().addAll(title, table, refresh);
        return box;
    }

    // ---------- Doctors Pane ----------
    private Node doctorsPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Doctors"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<DoctorRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<DoctorRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<DoctorRow,String> nameC = new TableColumn<>("Name"); nameC.setCellValueFactory(new PropertyValueFactory<>("name"));
        TableColumn<DoctorRow,String> specC = new TableColumn<>("Specialty"); specC.setCellValueFactory(new PropertyValueFactory<>("specialty"));
        TableColumn<DoctorRow,String> phoneC = new TableColumn<>("Phone"); phoneC.setCellValueFactory(new PropertyValueFactory<>("phone"));
        table.getColumns().addAll(idC, nameC, specC, phoneC);

        ObservableList<DoctorRow> data = FXCollections.observableArrayList();
        refreshDoctors(data);
        table.setItems(data);

        TextField nameF = new TextField(); nameF.setPromptText("Name");
        TextField specF = new TextField(); specF.setPromptText("Specialty");
        TextField phoneF = new TextField(); phoneF.setPromptText("Phone");
        Button add = new Button("Add"), upd = new Button("Update"), del = new Button("Delete");
        add.setOnAction(e -> {
            try { PreparedStatement ps = conn.prepareStatement("INSERT INTO doctors(name,specialty,phone) VALUES(?,?,?)"); ps.setString(1, nameF.getText().trim()); ps.setString(2, specF.getText().trim()); ps.setString(3, phoneF.getText().trim()); ps.executeUpdate(); ps.close(); refreshDoctors(data); nameF.clear(); specF.clear(); phoneF.clear(); } catch (Exception ex) { ex.printStackTrace(); showError("Add doctor failed"); }
        });
        upd.setOnAction(e -> {
            DoctorRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE doctors SET name=?,specialty=?,phone=? WHERE id=?"); ps.setString(1, nameF.getText().trim()); ps.setString(2, specF.getText().trim()); ps.setString(3, phoneF.getText().trim()); ps.setInt(4, sel.getId()); ps.executeUpdate(); ps.close(); refreshDoctors(data); } catch (Exception ex) { ex.printStackTrace(); showError("Update failed"); }
        });
        del.setOnAction(e -> { DoctorRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return; try { PreparedStatement ps = conn.prepareStatement("DELETE FROM doctors WHERE id=?"); ps.setInt(1, sel.getId()); ps.executeUpdate(); ps.close(); refreshDoctors(data); } catch (Exception ex) { ex.printStackTrace(); showError("Delete failed"); } });

        HBox form = new HBox(8, nameF, specF, phoneF, add, upd, del);
        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Appointments Pane ----------
    private Node appointmentsPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Appointments"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<ApptRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<ApptRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<ApptRow,String> patC = new TableColumn<>("Patient"); patC.setCellValueFactory(new PropertyValueFactory<>("patient"));
        TableColumn<ApptRow,String> docC = new TableColumn<>("Doctor"); docC.setCellValueFactory(new PropertyValueFactory<>("doctor"));
        TableColumn<ApptRow,String> dtC = new TableColumn<>("When"); dtC.setCellValueFactory(new PropertyValueFactory<>("datetime"));
        TableColumn<ApptRow,String> stC = new TableColumn<>("Status"); stC.setCellValueFactory(new PropertyValueFactory<>("status"));
        table.getColumns().addAll(idC, patC, docC, dtC, stC);

        ObservableList<ApptRow> data = FXCollections.observableArrayList(); refreshAppointments(data);
        table.setItems(data);

        ComboBox<ComboItem> patCB = new ComboBox<>(); refreshPatientCombo(patCB);
        ComboBox<ComboItem> docCB = new ComboBox<>(); refreshDoctorCombo(docCB);
        TextField whenF = new TextField(); whenF.setPromptText("YYYY-MM-DD HH:MM");
        Button add = new Button("Book"), cancel = new Button("Cancel"), refresh = new Button("Refresh");
        add.setOnAction(e -> {
            if (patCB.getValue()==null || docCB.getValue()==null || whenF.getText().trim().isEmpty()) { showError("Fill fields"); return; }
            try { PreparedStatement ps = conn.prepareStatement("INSERT INTO appointments(patient_id,doctor_id,datetime,status) VALUES(?,?,?,?)"); ps.setInt(1, patCB.getValue().id); ps.setInt(2, docCB.getValue().id); ps.setString(3, whenF.getText().trim()); ps.setString(4, "scheduled"); ps.executeUpdate(); ps.close(); refreshAppointments(data); whenF.clear(); } catch (Exception ex) { ex.printStackTrace(); showError("Booking failed"); }
        });
        cancel.setOnAction(e -> { ApptRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return; try { PreparedStatement ps = conn.prepareStatement("UPDATE appointments SET status=? WHERE id=?"); ps.setString(1,"cancelled"); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close(); refreshAppointments(data); } catch (Exception ex) { ex.printStackTrace(); showError("Cancel failed"); } });
        refresh.setOnAction(e -> refreshAppointments(data));

        HBox form = new HBox(8, patCB, docCB, whenF, add, cancel, refresh);
        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Lab Pane ----------
    private Node labPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Lab"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<LabRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<LabRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<LabRow,String> patC = new TableColumn<>("Patient"); patC.setCellValueFactory(new PropertyValueFactory<>("patient"));
        TableColumn<LabRow,String> testC = new TableColumn<>("Test"); testC.setCellValueFactory(new PropertyValueFactory<>("test"));
        TableColumn<LabRow,String> resC = new TableColumn<>("Result"); resC.setCellValueFactory(new PropertyValueFactory<>("result"));
        table.getColumns().addAll(idC, patC, testC, resC);

        ObservableList<LabRow> data = FXCollections.observableArrayList(); refreshLabs(data);
        table.setItems(data);

        ComboBox<ComboItem> patCB = new ComboBox<>(); refreshPatientCombo(patCB);
        TextField testF = new TextField(); testF.setPromptText("Test name");
        Button add = new Button("Add"), setRes = new Button("Set Result"), refresh = new Button("Refresh");
        add.setOnAction(e -> {
            if (patCB.getValue()==null) { showError("Select patient"); return; }
            try { PreparedStatement ps = conn.prepareStatement("INSERT INTO labs(patient_id,test_name,datetime,result) VALUES(?,?,?,?)"); ps.setInt(1, patCB.getValue().id); ps.setString(2, testF.getText().trim()); ps.setString(3, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.setString(4, "pending"); ps.executeUpdate(); ps.close(); refreshLabs(data); } catch (Exception ex) { ex.printStackTrace(); showError("Add test failed"); }
        });
        setRes.setOnAction(e -> {
            LabRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            TextInputDialog d = new TextInputDialog(sel.getResult()==null? "": sel.getResult());
            d.setHeaderText("Result");
            Optional<String> r = d.showAndWait();
            r.ifPresent(res -> {
                try { PreparedStatement ps = conn.prepareStatement("UPDATE labs SET result=? WHERE id=?"); ps.setString(1, res); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close(); refreshLabs(data); } catch (Exception ex) { ex.printStackTrace(); showError("Set result failed"); }
            });
        });
        refresh.setOnAction(e -> refreshLabs(data));

        HBox form = new HBox(8, patCB, testF, add, setRes, refresh);
        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Inpatient Pane ----------
    private Node inpatientPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Inpatient"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<InRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<InRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<InRow,String> patC = new TableColumn<>("Patient"); patC.setCellValueFactory(new PropertyValueFactory<>("patient"));
        TableColumn<InRow,String> bedC = new TableColumn<>("Bed"); bedC.setCellValueFactory(new PropertyValueFactory<>("bed"));
        TableColumn<InRow,String> wardC = new TableColumn<>("Ward"); wardC.setCellValueFactory(new PropertyValueFactory<>("ward"));
        TableColumn<InRow,String> notesC = new TableColumn<>("Notes"); notesC.setCellValueFactory(new PropertyValueFactory<>("notes"));
        table.getColumns().addAll(idC, patC, bedC, wardC, notesC);

        ObservableList<InRow> data = FXCollections.observableArrayList(); refreshInpatient(data);
        table.setItems(data);

        ComboBox<ComboItem> patCB = new ComboBox<>(); refreshPatientCombo(patCB);
        TextField bedF = new TextField(); bedF.setPromptText("Bed");
        TextField wardF = new TextField(); wardF.setPromptText("Ward");
        TextField notesF = new TextField(); notesF.setPromptText("Notes");
        Button admit = new Button("Admit"), discharge = new Button("Discharge");
        admit.setOnAction(e -> {
            if (patCB.getValue()==null) { showError("Select patient"); return; }
            try { PreparedStatement ps = conn.prepareStatement("INSERT INTO inpatient(patient_id,bed,ward,notes,admitted_at) VALUES(?,?,?,?,?)"); ps.setInt(1, patCB.getValue().id); ps.setString(2, bedF.getText().trim()); ps.setString(3, wardF.getText().trim()); ps.setString(4, notesF.getText().trim()); ps.setString(5, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.executeUpdate(); ps.close(); refreshInpatient(data); } catch (Exception ex) { ex.printStackTrace(); showError("Admit failed"); }
        });
        discharge.setOnAction(e -> {
            InRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE inpatient SET discharged_at=? WHERE id=?"); ps.setString(1, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))); ps.setInt(2, sel.getId()); ps.executeUpdate(); ps.close(); refreshInpatient(data); } catch (Exception ex) { ex.printStackTrace(); showError("Discharge failed"); }
        });

        HBox form = new HBox(8, patCB, bedF, wardF, notesF, admit, discharge);
        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Users Pane (admin) ----------
    private Node usersPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label title = new Label("Users (Admin)"); title.setFont(Font.font(16)); title.setStyle("-fx-text-fill: black;");

        TableView<UserRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<UserRow,Integer> idC = new TableColumn<>("ID"); idC.setCellValueFactory(new PropertyValueFactory<>("id"));
        TableColumn<UserRow,String> userC = new TableColumn<>("Username"); userC.setCellValueFactory(new PropertyValueFactory<>("username"));
        TableColumn<UserRow,String> roleC = new TableColumn<>("Role"); roleC.setCellValueFactory(new PropertyValueFactory<>("role"));
        TableColumn<UserRow,String> linkedC = new TableColumn<>("LinkedDoctor"); linkedC.setCellValueFactory(new PropertyValueFactory<>("linkedDoctor"));
        table.getColumns().addAll(idC, userC, roleC, linkedC);

        ObservableList<UserRow> data = FXCollections.observableArrayList();
        refreshUsers(data);
        table.setItems(data);

        TextField userF = new TextField(); userF.setPromptText("username");
        PasswordField passF = new PasswordField(); passF.setPromptText("password");
        ComboBox<String> roleBox = new ComboBox<>(); roleBox.getItems().addAll("admin","doctor","pharmacist","receptionist","accountant","lab","nurse","hr");
        ComboBox<ComboItem> docBox = new ComboBox<>(); refreshDoctorCombo(docBox);
        Button add = new Button("Add"), update = new Button("Update"), del = new Button("Delete");

        add.setOnAction(e -> {
            if (!"admin".equals(currentRole)) { showError("Admin only"); return; }
            if (userF.getText().trim().isEmpty() || passF.getText().trim().isEmpty() || roleBox.getValue()==null) { showError("Fill fields"); return; }
            try { PreparedStatement ps = conn.prepareStatement("INSERT INTO users(username,password,role,linked_doctor_id) VALUES(?,?,?,?)"); ps.setString(1, userF.getText().trim()); ps.setString(2, passF.getText().trim()); ps.setString(3, roleBox.getValue()); if (docBox.getValue()!=null) ps.setInt(4, docBox.getValue().id); else ps.setNull(4, Types.INTEGER); ps.executeUpdate(); ps.close(); refreshUsers(data); userF.clear(); passF.clear(); roleBox.setValue(null); } catch (Exception ex) { ex.printStackTrace(); showError("Add user failed"); }
        });

        update.setOnAction(e -> {
            if (!"admin".equals(currentRole)) { showError("Admin only"); return; }
            UserRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("UPDATE users SET username=?, role=?, linked_doctor_id=? WHERE id=?"); ps.setString(1, userF.getText().trim()); ps.setString(2, roleBox.getValue()); if (docBox.getValue()!=null) ps.setInt(3, docBox.getValue().id); else ps.setNull(3, Types.INTEGER); ps.setInt(4, sel.getId()); ps.executeUpdate(); ps.close(); refreshUsers(data); } catch (Exception ex) { ex.printStackTrace(); showError("Update failed"); }
        });

        del.setOnAction(e -> {
            if (!"admin".equals(currentRole)) { showError("Admin only"); return; }
            UserRow sel = table.getSelectionModel().getSelectedItem(); if (sel==null) return;
            try { PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE id=?"); ps.setInt(1, sel.getId()); ps.executeUpdate(); ps.close(); refreshUsers(data); } catch (Exception ex) { ex.printStackTrace(); showError("Delete failed"); }
        });

        HBox form = new HBox(8, userF, passF, roleBox, docBox, add, update, del);
        box.getChildren().addAll(title, table, form);
        return box;
    }

    // ---------- Clinics / Ops / NICU / Emergency / HR placeholders (but interactive) ----------
    private Node clinicsPane() {
        VBox box = new VBox(8); box.setPadding(new Insets(10));
        Label l = new Label("Clinics / OPD - quick visit recording (demo)");
        ComboBox<ComboItem> pat = new ComboBox<>(); refreshPatientCombo(pat);
        TextField notes = new TextField(); notes.setPromptText("Visit notes");
        Button rec = new Button("Record Visit");
        rec.setOnAction(e -> { if (pat.getValue()==null) { showError("Select patient"); return; } showInfo("Visit recorded (demo)."); });
        box.getChildren().addAll(l, pat, notes, rec); return box;
    }
    private Node operationsPane() { VBox box = new VBox(8); box.setPadding(new Insets(10)); Button b = new Button("Show today's ops (demo)"); b.setOnAction(e -> showInfo("No ops scheduled (demo).")); box.getChildren().addAll(new Label("Operations (demo)"), b); return box; }
    private Node nicuPane() { VBox box = new VBox(8); box.setPadding(new Insets(10)); Button b = new Button("NICU status (demo)"); b.setOnAction(e -> showInfo("NICU demo")); box.getChildren().addAll(new Label("NICU"), b); return box; }
    private Node hrPane() { VBox box = new VBox(8); box.setPadding(new Insets(10)); box.getChildren().addAll(new Label("HR Module (demo)"), new Button("Manage staff (demo)")); return box; }

    // ---------- Helper row classes and refresh methods ----------

    // PatientRow (match DB columns)
    public static class PatientRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty name = new SimpleStringProperty();
        private final StringProperty dob = new SimpleStringProperty();
        private final StringProperty nationalId = new SimpleStringProperty();
        private final StringProperty phone = new SimpleStringProperty();
        private final StringProperty address = new SimpleStringProperty();
        private final StringProperty department = new SimpleStringProperty();
        private final StringProperty admittedAt = new SimpleStringProperty();
        private final StringProperty notes = new SimpleStringProperty();
        private final StringProperty insurance = new SimpleStringProperty();

        PatientRow(int id, String name, String dob, String nationalId, String phone, String address, String department, String admittedAt, String notes, String insurance) {
            this.id.set(id); this.name.set(name); this.dob.set(dob); this.nationalId.set(nationalId); this.phone.set(phone); this.address.set(address); this.department.set(department); this.admittedAt.set(admittedAt); this.notes.set(notes); this.insurance.set(insurance);
        }

        public int getId(){ return id.get(); }
        public String getName(){ return name.get(); }
        public String getDob(){ return dob.get(); }
        public String getNationalId(){ return nationalId.get(); }
        public String getPhone(){ return phone.get(); }
        public String getAddress(){ return address.get(); }
        public String getDepartment(){ return department.get(); }
        public String getAdmittedAt(){ return admittedAt.get(); }
        public String getNotes(){ return notes.get(); }
        public String getInsurance(){ return insurance.get(); }
    }

    private void refreshPatients(ObservableList<PatientRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name,dob,national_id,phone,address,department,admitted_at,notes,insurance FROM patients ORDER BY id DESC");
                while (rs.next()) {
                    data.add(new PatientRow(rs.getInt("id"), rs.getString("name"), rs.getString("dob"), rs.getString("national_id"), rs.getString("phone"), rs.getString("address"), rs.getString("department"), rs.getString("admitted_at"), rs.getString("notes"), rs.getString("insurance")));
                }
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    private void refreshPatientsForDepartment(ObservableList<PatientRow> data, String department) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT id,name,dob,national_id,phone,address,department,admitted_at,notes,insurance FROM patients WHERE department=? ORDER BY id DESC");
                ps.setString(1, department);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new PatientRow(rs.getInt("id"), rs.getString("name"), rs.getString("dob"), rs.getString("national_id"), rs.getString("phone"), rs.getString("address"), rs.getString("department"), rs.getString("admitted_at"), rs.getString("notes"), rs.getString("insurance")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Pharmacy
    public static class PharmRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty name = new SimpleStringProperty();
        private final IntegerProperty qty = new SimpleIntegerProperty();
        private final DoubleProperty price = new SimpleDoubleProperty();
        private final StringProperty batch = new SimpleStringProperty();
        private final StringProperty expiry = new SimpleStringProperty();
        PharmRow(int id, String name, int qty, double price, String batch, String expiry) { this.id.set(id); this.name.set(name); this.qty.set(qty); this.price.set(price); this.batch.set(batch); this.expiry.set(expiry); }
        public int getId(){ return id.get(); } public String getName(){ return name.get(); } public int getQty(){ return qty.get(); } public double getPrice(){ return price.get(); } public String getBatch(){ return batch.get(); } public String getExpiry(){ return expiry.get(); }
    }
    private void refreshPharmacy(ObservableList<PharmRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name,qty,price,batch,expiry FROM pharmacy ORDER BY id DESC");
                while (rs.next()) data.add(new PharmRow(rs.getInt("id"), rs.getString("name"), rs.getInt("qty"), rs.getDouble("price"), rs.getString("batch"), rs.getString("expiry")));
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Bills
    public static class BillRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty patient = new SimpleStringProperty();
        private final DoubleProperty amount = new SimpleDoubleProperty();
        private final StringProperty details = new SimpleStringProperty();
        BillRow(int id, String patient, double amount, String details) { this.id.set(id); this.patient.set(patient); this.amount.set(amount); this.details.set(details); }
        public int getId(){ return id.get(); } public String getPatient(){ return patient.get(); } public double getAmount(){ return amount.get(); } public String getDetails(){ return details.get(); }
    }
    private void refreshBills(ObservableList<BillRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT b.id, p.name patient, b.amount, b.details FROM bills b LEFT JOIN patients p ON b.patient_id=p.id ORDER BY b.id DESC");
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new BillRow(rs.getInt("id"), rs.getString("patient"), rs.getDouble("amount"), rs.getString("details")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Doctors
    public static class DoctorRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty name = new SimpleStringProperty();
        private final StringProperty specialty = new SimpleStringProperty();
        private final StringProperty phone = new SimpleStringProperty();
        DoctorRow(int id, String name, String specialty, String phone) { this.id.set(id); this.name.set(name); this.specialty.set(specialty); this.phone.set(phone); }
        public int getId(){ return id.get(); } public String getName(){ return name.get(); } public String getSpecialty(){ return specialty.get(); } public String getPhone(){ return phone.get(); }
    }
    private void refreshDoctors(ObservableList<DoctorRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name,specialty,phone FROM doctors ORDER BY id DESC");
                while (rs.next()) data.add(new DoctorRow(rs.getInt("id"), rs.getString("name"), rs.getString("specialty"), rs.getString("phone")));
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Appointments
    public static class ApptRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty patient = new SimpleStringProperty();
        private final StringProperty doctor = new SimpleStringProperty();
        private final StringProperty datetime = new SimpleStringProperty();
        private final StringProperty status = new SimpleStringProperty();
        ApptRow(int id, String patient, String doctor, String datetime, String status) { this.id.set(id); this.patient.set(patient); this.doctor.set(doctor); this.datetime.set(datetime); this.status.set(status); }
        public int getId(){ return id.get(); } public String getPatient(){ return patient.get(); } public String getDoctor(){ return doctor.get(); } public String getDatetime(){ return datetime.get(); } public String getStatus(){ return status.get(); }
    }
    private void refreshAppointments(ObservableList<ApptRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT a.id, p.name patient, d.name doctor, a.datetime, a.status FROM appointments a LEFT JOIN patients p ON a.patient_id=p.id LEFT JOIN doctors d ON a.doctor_id=d.id ORDER BY a.id DESC");
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new ApptRow(rs.getInt("id"), rs.getString("patient"), rs.getString("doctor"), rs.getString("datetime"), rs.getString("status")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Labs
    public static class LabRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty patient = new SimpleStringProperty();
        private final StringProperty test = new SimpleStringProperty();
        private final StringProperty result = new SimpleStringProperty();
        LabRow(int id, String patient, String test, String result) { this.id.set(id); this.patient.set(patient); this.test.set(test); this.result.set(result); }
        public int getId(){ return id.get(); } public String getPatient(){ return patient.get(); } public String getTest(){ return test.get(); } public String getResult(){ return result.get(); }
    }
    private void refreshLabs(ObservableList<LabRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT l.id, p.name patient, l.test_name, l.result FROM labs l LEFT JOIN patients p ON l.patient_id=p.id ORDER BY l.id DESC");
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new LabRow(rs.getInt("id"), rs.getString("patient"), rs.getString("test_name"), rs.getString("result")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Inpatient
    public static class InRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty patient = new SimpleStringProperty();
        private final StringProperty bed = new SimpleStringProperty();
        private final StringProperty ward = new SimpleStringProperty();
        private final StringProperty notes = new SimpleStringProperty();
        InRow(int id, String patient, String bed, String ward, String notes) { this.id.set(id); this.patient.set(patient); this.bed.set(bed); this.ward.set(ward); this.notes.set(notes); }
        public int getId(){ return id.get(); } public String getPatient(){ return patient.get(); } public String getBed(){ return bed.get(); } public String getWard(){ return ward.get(); } public String getNotes(){ return notes.get(); }
    }
    private void refreshInpatient(ObservableList<InRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT i.id, p.name patient, i.bed, i.ward, i.notes FROM inpatient i LEFT JOIN patients p ON i.patient_id=p.id ORDER BY i.id DESC");
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new InRow(rs.getInt("id"), rs.getString("patient"), rs.getString("bed"), rs.getString("ward"), rs.getString("notes")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // HR
    public static class HRRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty name = new SimpleStringProperty();
        private final StringProperty role = new SimpleStringProperty();
        private final StringProperty phone = new SimpleStringProperty();
        HRRow(int id, String name, String role, String phone) { this.id.set(id); this.name.set(name); this.role.set(role); this.phone.set(phone); }
        public int getId(){ return id.get(); } public String getName(){ return name.get(); } public String getRole(){ return role.get(); } public String getPhone(){ return phone.get(); }
    }
    private void refreshHR(ObservableList<HRRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name,role,phone,hire_date FROM hr ORDER BY id DESC");
                while (rs.next()) data.add(new HRRow(rs.getInt("id"), rs.getString("name"), rs.getString("role"), rs.getString("phone")));
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Users
    public static class UserRow {
        private final IntegerProperty id = new SimpleIntegerProperty();
        private final StringProperty username = new SimpleStringProperty();
        private final StringProperty role = new SimpleStringProperty();
        private final StringProperty linkedDoctor = new SimpleStringProperty();
        UserRow(int id, String username, String role, String linkedDoctor) { this.id.set(id); this.username.set(username); this.role.set(role); this.linkedDoctor.set(linkedDoctor); }
        public int getId(){ return id.get(); } public String getUsername(){ return username.get(); } public String getRole(){ return role.get(); } public String getLinkedDoctor(){ return linkedDoctor.get(); }
    }
    private void refreshUsers(ObservableList<UserRow> data) {
        Platform.runLater(() -> {
            data.clear();
            try {
                PreparedStatement ps = conn.prepareStatement("SELECT u.id,u.username,u.role,d.name dname FROM users u LEFT JOIN doctors d ON u.linked_doctor_id=d.id ORDER BY u.id DESC");
                ResultSet rs = ps.executeQuery();
                while (rs.next()) data.add(new UserRow(rs.getInt("id"), rs.getString("username"), rs.getString("role"), rs.getString("dname")));
                rs.close(); ps.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    // Combo utilities
    public static class ComboItem { final int id; final String label; ComboItem(int id, String label){ this.id=id; this.label=label; } @Override public String toString(){ return label; } }
    private void refreshPatientCombo(ComboBox<ComboItem> cb) {
        Platform.runLater(() -> {
            cb.getItems().clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name FROM patients ORDER BY name");
                while (rs.next()) cb.getItems().add(new ComboItem(rs.getInt("id"), rs.getString("name")));
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }
    private void refreshDoctorCombo(ComboBox<ComboItem> cb) {
        Platform.runLater(() -> {
            cb.getItems().clear();
            try {
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT id,name FROM doctors ORDER BY name");
                while (rs.next()) cb.getItems().add(new ComboItem(rs.getInt("id"), rs.getString("name")));
                rs.close(); st.close();
            } catch (Exception e) { e.printStackTrace(); }
        });
    }

    private List<Integer> getAllPatientIds() {
        List<Integer> ids = new ArrayList<>();
        try {
            Statement st = conn.createStatement();
            ResultSet rs = st.executeQuery("SELECT id FROM patients");
            while (rs.next()) ids.add(rs.getInt("id"));
            rs.close(); st.close();
        } catch (Exception e) { e.printStackTrace(); }
        return ids;
    }

    // Permission helper
    private boolean allowed(String action) {
        if (currentRole==null) return false;
        if ("admin".equals(currentRole)) return true;
        Map<String, Set<String>> perms = new HashMap<>();
        perms.put("receptionist", Set.of("patients:create","appointments:create","patients:view"));
        perms.put("doctor", Set.of("patients:view","appointments:view","labs:view","labs:update"));
        perms.put("pharmacist", Set.of("pharmacy:manage","pharmacy:dispense"));
        perms.put("accountant", Set.of("bills:create","bills:view"));
        perms.put("lab", Set.of("labs:create","labs:view","labs:update"));
        perms.put("nurse", Set.of("inpatient:view","inpatient:create","inpatient:update"));
        Set<String> my = perms.getOrDefault(currentRole, Set.of());
        return my.contains(action) || my.contains(action.split(":")[0] + ":view") || "admin".equals(currentRole);
    }

    // Alerts
    private void showError(String m) { Platform.runLater(() -> { Alert a = new Alert(Alert.AlertType.ERROR, m, ButtonType.OK); a.setHeaderText(null); a.showAndWait(); }); }
    private void showInfo(String m) { Platform.runLater(() -> { Alert a = new Alert(Alert.AlertType.INFORMATION, m, ButtonType.OK); a.setHeaderText(null); a.showAndWait(); }); }

    @Override public void stop() throws Exception { closeConn(); super.stop(); }

    public static void main(String[] args) { launch(args); }
}
// error in clink and operation and hr parts there are the only parts not working