package gov.ssm.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RegistrationForm {
    @NotBlank(message = "C-DAC email address is required.")
    @Email
    @Size(max = 254)
    @Pattern(regexp = "^[A-Za-z0-9._%+-]+@cdac\\.in$", flags = Pattern.Flag.CASE_INSENSITIVE,
            message = "Use your C-DAC email address ending in @cdac.in.")
    private String email;
    private String paperId;
    private String patentId;
    private String empId;
    private String username;
    private String team;

    public RegistrationForm() {}
    public RegistrationForm(String email) { this.email = email; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPaperId() { return paperId; }
    public void setPaperId(String paperId) { this.paperId = paperId; }
    public String getPatentId() { return patentId; }
    public void setPatentId(String patentId) { this.patentId = patentId; }
    public String getEmpId() { return empId; }
    public void setEmpId(String empId) { this.empId = empId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getTeam() { return team; }
    public void setTeam(String team) { this.team = team; }
}
