-- Allow NULL values for unit_nav in fund_nav table
-- Reason: The ranking API (fund.eastmoney.com) only returns daily return percentage,
-- not the actual unit NAV. Previously, the code incorrectly copied the previous day's
-- NAV value, creating chains of incorrect data (especially for money market funds).
-- Now we allow NULL so the system can store just the daily return and populate
-- the actual NAV later via the batch API (fetchActualNavAfterClose).

ALTER TABLE fund_nav MODIFY COLUMN unit_nav decimal(10,4) NULL;
