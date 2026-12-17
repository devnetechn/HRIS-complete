package com.company.hris.payroll.infrastructure;

import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.company.hris.contracts.payroll.CompanyProfileRequest;

/** The single company_profile row, printed on payslips. */
@Repository
public class CompanyProfileStore {

    private final JdbcTemplate jdbc;

    public CompanyProfileStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<CompanyProfileRequest> get() {
        return jdbc.query("""
                select registered_name, trade_name, tin, sss_employer_no, philhealth_employer_no,
                       pagibig_employer_no, address_line, city, province, postal_code, phone, email
                from company_profile where id = 1
                """, (rs, n) -> new CompanyProfileRequest(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                rs.getString(10), rs.getString(11), rs.getString(12))).stream().findFirst();
    }

    public void save(CompanyProfileRequest p) {
        jdbc.update("""
                insert into company_profile (id, registered_name, trade_name, tin, sss_employer_no,
                    philhealth_employer_no, pagibig_employer_no, address_line, city, province, postal_code, phone,
                    email)
                values (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (id) do update set registered_name = excluded.registered_name,
                    trade_name = excluded.trade_name, tin = excluded.tin, sss_employer_no = excluded.sss_employer_no,
                    philhealth_employer_no = excluded.philhealth_employer_no,
                    pagibig_employer_no = excluded.pagibig_employer_no, address_line = excluded.address_line,
                    city = excluded.city, province = excluded.province, postal_code = excluded.postal_code,
                    phone = excluded.phone, email = excluded.email
                """, p.registeredName(), p.tradeName(), p.tin(), p.sssEmployerNo(), p.philhealthEmployerNo(),
                p.pagibigEmployerNo(), p.addressLine(), p.city(), p.province(), p.postalCode(), p.phone(), p.email());
    }
}
