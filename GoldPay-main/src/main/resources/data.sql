-- Seed the demo payer only once. On a file-backed database data.sql runs on
-- every start, so a plain INSERT would fail with a duplicate key and a MERGE
-- would reset the balance back to the seed value after every restart. The
-- NOT EXISTS guard keeps an existing wallet (and its spent balance) untouched.
INSERT INTO USER_INFO (USER_ID, BALANCE, PASSWORD, USER_NAME, VALID_ACCOUNT)
SELECT '12344321', 9999999.00, 'password', 'admin', 'Y'
WHERE NOT EXISTS (SELECT 1 FROM USER_INFO WHERE USER_ID = '12344321');
