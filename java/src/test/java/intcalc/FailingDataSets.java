package intcalc;

import java.util.ArrayList;
import java.util.List;

/** DataSets that returns a chosen FILE STATUS from one I/O statement, and records the calls made. */
class FailingDataSets extends DataSets {
    private final String failOn;
    private final String status;
    final List<String> accountReads = new ArrayList<>();
    final List<String> accountRewrites = new ArrayList<>();

    FailingDataSets(Paths paths, String failOn, String status) {
        super(paths);
        this.failOn = failOn;
        this.status = status;
    }

    static FailingDataSets recording(Paths paths) {
        return new FailingDataSets(paths, "", "00");
    }

    private boolean fails(String statement) {
        return statement.equals(failOn);
    }

    @Override
    String openTcatbal() {
        return fails("openTcatbal") ? status : super.openTcatbal();
    }

    @Override
    String openXref() {
        return fails("openXref") ? status : super.openXref();
    }

    @Override
    String openDiscgrp() {
        return fails("openDiscgrp") ? status : super.openDiscgrp();
    }

    @Override
    String openAccount() {
        return fails("openAccount") ? status : super.openAccount();
    }

    @Override
    String openTransact() {
        return fails("openTransact") ? status : super.openTransact();
    }

    @Override
    Read<TranCatBalance> readNextTcatbal() {
        return fails("readNextTcatbal") ? new Read<>(status, null) : super.readNextTcatbal();
    }

    @Override
    Read<Account> readAccount(String acctId) {
        accountReads.add(acctId);
        return super.readAccount(acctId);
    }

    @Override
    Read<DisclosureGroup> readDiscgrp(String key) {
        return fails("readDiscgrp") ? new Read<>(status, null) : super.readDiscgrp(key);
    }

    @Override
    String rewriteAccount(Account account) {
        accountRewrites.add(account.id());
        return fails("rewriteAccount") ? status : super.rewriteAccount(account);
    }

    @Override
    String writeTransaction(Transaction transaction) {
        return fails("writeTransaction") ? status : super.writeTransaction(transaction);
    }

    @Override
    String closeTcatbal() {
        return fails("closeTcatbal") ? status : super.closeTcatbal();
    }

    @Override
    String closeXref() {
        return fails("closeXref") ? status : super.closeXref();
    }

    @Override
    String closeDiscgrp() {
        return fails("closeDiscgrp") ? status : super.closeDiscgrp();
    }

    @Override
    String closeAccount() {
        return fails("closeAccount") ? status : super.closeAccount();
    }

    @Override
    String closeTransact() {
        return fails("closeTransact") ? status : super.closeTransact();
    }
}
