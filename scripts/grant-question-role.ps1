param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-zA-Z0-9_]{3,24}$')][string]$Username,
    [Parameter(Mandatory=$true)][ValidateSet('AUTHOR','REVIEWER','ADMIN','USER')][string]$Role,
    [string]$Container='z365-postgres'
)
$ErrorActionPreference='Stop'
if ($Container -notmatch '^[a-zA-Z0-9_.-]+$') { throw 'Use a literal Docker container name.' }
$roleAuthority="ROLE_$Role"
$eventId=[Guid]::NewGuid().ToString()
$sql=@'
BEGIN;
WITH changed AS (
 UPDATE users SET role=:'role',updated_at=CURRENT_TIMESTAMP
 WHERE lower(username)=lower(:'username') RETURNING id,username
)
INSERT INTO question_audit (id,actor_id,action,detail)
SELECT :'event','OPERATOR','ROLE_ASSIGNED','Account ' || id || ' assigned ' || :'role' FROM changed;
SELECT username,role FROM users WHERE lower(username)=lower(:'username');
COMMIT;
'@
$sql | docker exec -i $Container sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -v "username=$1" -v "role=$2" -v "event=$3"' -- $Username $roleAuthority $eventId
if ($LASTEXITCODE -ne 0) { throw 'Role provisioning failed. Apply the Question Studio migration first.' }
Write-Host 'Sign out and sign in again to use the assigned role. Revoke active sessions when reducing a role.'
