INSERT INTO tblYRCGroups (groupName, groupDesc) VALUES ('HTAccess Staff', 'Listed in the .htaccess file of every project data folder');

-- Check this list against the staff on the server before running the script.
INSERT INTO tblYRCGroupMembers (groupID, researcherID)
SELECT g.groupID, u.researcherID
FROM tblYRCGroups g JOIN tblUsers u ON u.username IN ('engj', 'hoopmann', 'mriffle', 'vsharma')
WHERE g.groupName = 'HTAccess Staff';
