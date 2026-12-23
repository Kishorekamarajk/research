package gov.ssm.auth.dao;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_credential")
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Keep both legacy email columns synchronized. Existing deployments use
    // mail_id, while the RPA account table also enforces email as NOT NULL.
    @Column(name = "email", length = 254)
    private String legacyEmail;

    @Column(name = "mail_id", nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "paper_id") private String paperId;
    @Column(name = "patent_id") private String patentId;
    @Column(name = "emp_id") private String empId;
    @Column(name = "username", length = 255) private String username;
    @Column(name = "team", length = 255) private String team;

    @Column(name = "password", nullable = false, length = 60)
    private String password;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    protected AppUser() {}

    public AppUser(String email, String password) {
        this(email, password, null, null, null, null, null);
    }

    public AppUser(String email, String password, String paperId, String patentId, String empId,
            String username, String team) {
        this.email = email;
        this.legacyEmail = email;
        this.password = password;
        this.paperId = paperId;
        this.patentId = patentId;
        this.empId = empId;
        this.username = username;
        this.team = team;
        this.mustChangePassword = true;
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPaperId() { return paperId; }
    public String getPatentId() { return patentId; }
    public String getEmpId() { return empId; }
    public String getUsername() { return username; }
    public String getTeam() { return team; }
    public String getPassword() { return password; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public void changePassword(String password) {
        this.password = password;
        this.mustChangePassword = false;
    }
}
