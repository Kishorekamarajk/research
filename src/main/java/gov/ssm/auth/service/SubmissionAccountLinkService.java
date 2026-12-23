package gov.ssm.auth.service;

import gov.ssm.auth.dao.AppUser;
import gov.ssm.auth.repository.AppUserRepository;
import gov.ssm.auth.repository.PaperInformationRepository;
import gov.ssm.auth.repository.PatentInformationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubmissionAccountLinkService {
    private final AppUserRepository users;
    private final PaperInformationRepository papers;
    private final PatentInformationRepository patents;

    public SubmissionAccountLinkService(AppUserRepository users, PaperInformationRepository papers, PatentInformationRepository patents) {
        this.users = users; this.papers = papers; this.patents = patents;
    }

    @Transactional
    public void claimFor(AppUser user) {
        papers.findAllByUserIsNull().stream()
                .filter(record -> record.getUserEmail() != null && record.getUserEmail().equalsIgnoreCase(user.getEmail()))
                .forEach(record -> record.assignUser(user));
        patents.findAllByUserIsNull().stream()
                .filter(record -> record.getUserEmail() != null && record.getUserEmail().equalsIgnoreCase(user.getEmail()))
                .forEach(record -> record.assignUser(user));
    }
}
