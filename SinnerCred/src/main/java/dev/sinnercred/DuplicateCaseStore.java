package dev.sinnercred;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class DuplicateCaseStore {
    private final Connection connection;

    DuplicateCaseStore(Connection connection) {
        this.connection = connection;
    }

    Case observe(String token, String details, long now) throws SQLException {
        return observe(token, details, now, 2);
    }

    Case observe(String token, String details, long now, int copies) throws SQLException {
        if (copies < 1) {
            throw new IllegalArgumentException("Token copy count must be positive");
        }
        String activeId = null;
        try (PreparedStatement query = connection.prepareStatement("SELECT id FROM sc_cases WHERE token_id = ? AND active = 1")) {
            query.setString(1, token);
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) {
                    activeId = result.getString(1);
                }
            }
        }
        if (activeId != null) {
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE sc_cases SET details = ?, copy_count = CASE WHEN copy_count < ? THEN ? ELSE copy_count END, last_observed_at = ? WHERE id = ?")) {
                update.setString(1, details.length() > 4000 ? details.substring(0, 4000) : details);
                update.setInt(2, copies);
                update.setInt(3, copies);
                update.setLong(4, now);
                update.setString(5, activeId);
                update.executeUpdate();
            }
            return null;
        }
        String id = UUID.randomUUID().toString();
        String evidence = details.length() > 4000 ? details.substring(0, 4000) : details;
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_cases (id, token_id, detected_at, details, active, accused_id, accused_name, confirmed_by, copy_count, last_observed_at) VALUES (?, ?, ?, ?, 1, '', '', '', ?, ?)")) {
            insert.setString(1, id);
            insert.setString(2, token);
            insert.setLong(3, now);
            insert.setString(4, evidence);
            insert.setInt(5, copies);
            insert.setLong(6, now);
            insert.executeUpdate();
        }
        return new Case(id, token, now, evidence, copies);
    }

    void finishScan(Set<String> seen) throws SQLException {
        finishScan(seen, System.currentTimeMillis());
    }

    void finishScan(Set<String> seen, long now) throws SQLException {
        long staleBefore = now - 90_000L;
        try (PreparedStatement update = connection.prepareStatement(
            "UPDATE sc_cases SET active = 0 WHERE active = 1 AND last_observed_at < ?")) {
            update.setLong(1, staleBefore);
            update.executeUpdate();
        }
    }

    List<Case> unconfirmedCases(int page) throws SQLException {
        List<Case> cases = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT id, token_id, detected_at, details, copy_count FROM sc_cases WHERE confirmed_by = '' ORDER BY detected_at DESC LIMIT 20 OFFSET ?")) {
            query.setLong(1, (long) (page - 1) * 20L);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    cases.add(new Case(result.getString(1), result.getString(2), result.getLong(3), result.getString(4), result.getInt(5)));
                }
            }
        }
        return cases;
    }

    Confirmation confirm(String caseId, UUID accused, String name, String admin,
                         boolean voteEnabled, int threshold, long voteEnds, int minimumVotes) throws SQLException {
        connection.setAutoCommit(false);
        try {
            String token;
            int copies;
            try (PreparedStatement query = connection.prepareStatement(
                "SELECT token_id, copy_count FROM sc_cases WHERE id = ? AND confirmed_by = ''")) {
                query.setString(1, caseId);
                try (ResultSet result = query.executeQuery()) {
                    if (!result.next()) {
                        connection.rollback();
                        return null;
                    }
                    token = result.getString(1);
                    copies = result.getInt(2);
                }
            }
            try (PreparedStatement update = connection.prepareStatement("UPDATE sc_cases SET accused_id = ?, accused_name = ?, confirmed_by = ? WHERE id = ? AND confirmed_by = ''")) {
                update.setString(1, accused.toString());
                update.setString(2, name);
                update.setString(3, admin);
                update.setString(4, caseId);
                if (update.executeUpdate() == 0) {
                    connection.rollback();
                    return null;
                }
            }
            int count = infractions(accused);
            String voteId = null;
            if (voteEnabled && count >= threshold && copies >= 2 && tokenIsActive(token) && !hasOpenVote(accused)) {
                voteId = UUID.randomUUID().toString();
                try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_votes (id, case_id, accused_id, accused_name, ends_at, minimum_votes, status) VALUES (?, ?, ?, ?, ?, ?, 'OPEN')")) {
                    insert.setString(1, voteId);
                    insert.setString(2, caseId);
                    insert.setString(3, accused.toString());
                    insert.setString(4, name);
                    insert.setLong(5, voteEnds);
                    insert.setInt(6, minimumVotes);
                    insert.executeUpdate();
                }
            }
            connection.commit();
            return new Confirmation(count, voteId);
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    boolean dismiss(String caseId, String admin) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE sc_cases SET confirmed_by = ? WHERE id = ? AND confirmed_by = ''")) {
            update.setString(1, "Dismissed by " + admin);
            update.setString(2, caseId);
            return update.executeUpdate() == 1;
        }
    }

    int infractions(UUID player) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT COUNT(*) FROM sc_cases WHERE accused_id = ? AND confirmed_by <> ''")) {
            query.setString(1, player.toString());
            try (ResultSet result = query.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    List<ConfirmedCase> confirmedCases(UUID player) throws SQLException {
        List<ConfirmedCase> cases = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT c.id, c.token_id, c.detected_at, c.details, c.confirmed_by, v.status FROM sc_cases c LEFT JOIN sc_votes v ON v.case_id = c.id WHERE c.accused_id = ? AND c.confirmed_by <> '' ORDER BY c.detected_at DESC LIMIT 20")) {
            query.setString(1, player.toString());
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    cases.add(new ConfirmedCase(result.getString(1), result.getString(2), result.getLong(3),
                        result.getString(4), result.getString(5), result.getString(6)));
                }
            }
        }
        return cases;
    }

    private boolean hasOpenVote(UUID accused) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT id FROM sc_votes WHERE accused_id = ? AND status IN ('OPEN', 'BAN_PENDING')")) {
            query.setString(1, accused.toString());
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean tokenIsActive(String token) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT status FROM sc_tokens WHERE token_id = ?")) {
            query.setString(1, token);
            try (ResultSet result = query.executeQuery()) {
                return result.next() && "ACTIVE".equalsIgnoreCase(result.getString(1));
            }
        }
    }

    List<Vote> votes(String status) throws SQLException {
        List<Vote> votes = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(
            "SELECT v.id, v.accused_id, v.accused_name, v.ends_at, v.minimum_votes, c.token_id, c.copy_count "
                + "FROM sc_votes v JOIN sc_cases c ON c.id = v.case_id WHERE v.status = ?")) {
            query.setString(1, status);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    votes.add(new Vote(result.getString(1), UUID.fromString(result.getString(2)), result.getString(3),
                        result.getLong(4), result.getInt(5), result.getString(6), result.getInt(7)));
                }
            }
        }
        return votes;
    }

    VoteResult vote(String id, UUID voter, String choice, long now) throws SQLException {
        if (!choice.equals("ban") && !choice.equals("keep")) {
            return VoteResult.INVALID;
        }
        Vote vote = null;
        for (Vote candidate : votes("OPEN")) {
            if (candidate.id().equals(id)) {
                vote = candidate;
                break;
            }
        }
        if (vote == null || vote.endsAt() <= now) {
            return VoteResult.CLOSED;
        }
        if (vote.accused().equals(voter)) {
            return VoteResult.ACCUSED;
        }
        try (PreparedStatement query = connection.prepareStatement("SELECT voter_id FROM sc_ballots WHERE vote_id = ? AND voter_id = ?")) {
            query.setString(1, id);
            query.setString(2, voter.toString());
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) {
                    return VoteResult.ALREADY_VOTED;
                }
            }
        }
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_ballots (vote_id, voter_id, choice) VALUES (?, ?, ?)")) {
            insert.setString(1, id);
            insert.setString(2, voter.toString());
            insert.setString(3, choice);
            insert.executeUpdate();
        }
        return VoteResult.ACCEPTED;
    }

    Tally tally(String id) throws SQLException {
        int ban = 0;
        int keep = 0;
        try (PreparedStatement query = connection.prepareStatement("SELECT choice FROM sc_ballots WHERE vote_id = ?")) {
            query.setString(1, id);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    if ("ban".equals(result.getString(1))) {
                        ban++;
                    } else if ("keep".equals(result.getString(1))) {
                        keep++;
                    }
                }
            }
        }
        return new Tally(ban, keep);
    }

    void setVoteStatus(String id, String expected, String status) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE sc_votes SET status = ? WHERE id = ? AND status = ?")) {
            update.setString(1, status);
            update.setString(2, id);
            update.setString(3, expected);
            if (update.executeUpdate() != 1) {
                throw new SQLException("Vote status changed unexpectedly: " + id);
            }
        }
    }

    record Case(String id, String token, long detectedAt, String details, int copies) {}
    record ConfirmedCase(String id, String token, long detectedAt, String details, String confirmedBy, String voteStatus) {}
    record Confirmation(int infractions, String voteId) {}
    record Vote(String id, UUID accused, String name, long endsAt, int minimumVotes, String token, int copies) {}
    record Tally(int ban, int keep) {}
    enum VoteResult { ACCEPTED, INVALID, CLOSED, ACCUSED, ALREADY_VOTED }
}
