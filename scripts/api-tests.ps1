<#
Runs the TC-01..TC-22 sequence from TEST_CASES.md against a running, freshly started app.
Usage:  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\api-tests.ps1 [-BaseUrl http://localhost:8080]
Works in Windows PowerShell 5.1 and PowerShell 7. State is in memory: restart the app before every run.
#>
param([string]$BaseUrl = 'http://localhost:8080')

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$Offering = "$BaseUrl/api/offerings/CS201"
$script:Passed = 0
$script:Failed = 0

# Sends a request and returns an object with Status (int, 0 if unreachable) and Json (parsed body or $null).
function Send-Request([string]$Method, [string]$Url, [string]$Body = $null, [string]$ContentType = 'application/json') {
    $params = @{ Uri = $Url; Method = $Method; UseBasicParsing = $true; TimeoutSec = 15 }
    if ($Body) { $params.Body = $Body; $params.ContentType = $ContentType }
    $status = 0
    $text = ''
    try {
        $r = Invoke-WebRequest @params
        $status = [int]$r.StatusCode
        $text = [string]$r.Content
    } catch {
        $resp = $_.Exception.Response
        if ($null -ne $resp) {
            # Non-2xx throws in Windows PowerShell 5.1 and PowerShell 7; read status and body from the error.
            $status = [int]$resp.StatusCode
            if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
                $text = $_.ErrorDetails.Message
            } else {
                try {
                    $reader = New-Object System.IO.StreamReader($resp.GetResponseStream())
                    $text = $reader.ReadToEnd()
                    $reader.Close()
                } catch { $text = '' }
            }
        }
    }
    $json = $null
    if ($text) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return New-Object psobject -Property @{ Status = $status; Json = $json }
}

# Text form of a field: null -> 'null', arrays -> '[a,b]', everything else -> string.
function Get-Field($Json, [string]$Name) {
    if ($null -eq $Json) { return '<no body>' }
    $prop = $Json.PSObject.Properties[$Name]
    if ($null -eq $prop) { return '<missing>' }
    $v = $prop.Value
    if ($null -eq $v) { return 'null' }
    if ($v -is [System.Array]) { return '[' + (($v | ForEach-Object { [string]$_ }) -join ',') + ']' }
    return [string]$v
}

function Test-Case([string]$Id, [string]$Name, $Response, [int]$WantStatus, [hashtable]$Fields = @{}) {
    $problems = @()
    if ($Response.Status -ne $WantStatus) { $problems += "status $($Response.Status) (expected $WantStatus)" }
    foreach ($key in $Fields.Keys) {
        $got = Get-Field $Response.Json $key
        if ($got -ne [string]$Fields[$key]) { $problems += "$key=$got (expected $($Fields[$key]))" }
    }
    if ($problems.Count -eq 0) {
        Write-Host "PASS $Id $Name"
        $script:Passed++
    } else {
        Write-Host "FAIL $Id $Name -- $($problems -join '; ')"
        $script:Failed++
    }
}

function Invoke-Enroll([string]$Learner) { Send-Request 'POST' "$Offering/enrollments" ('{"learnerId":"' + $Learner + '"}') }
function Invoke-Drop([string]$Learner) { Send-Request 'DELETE' "$Offering/enrollments/$Learner" }

# Pre-flight: app reachable and in its fresh state
$pre = Send-Request 'GET' $Offering
if ($pre.Status -ne 200) {
    Write-Host "ERROR: cannot reach $Offering (HTTP status $($pre.Status)). Start the app first: mvn spring-boot:run"
    exit 2
}
$enrolledNow = Get-Field $pre.Json 'enrolledCount'
$waitNow = Get-Field $pre.Json 'waitlistedLearnerIds'
if ($enrolledNow -ne '0' -or $waitNow -ne '[]') {
    Write-Host "ERROR: the offering is not in its fresh state (enrolledCount=$enrolledNow, waitlist=$waitNow)."
    Write-Host 'State is kept in memory and there is no reset endpoint. Restart the app and run this script again.'
    exit 3
}

Test-Case 'TC-01' 'get fresh offering' $pre 200 @{ offeringId = 'CS201'; capacity = '2'; enrolledCount = '0'; seatsAvailable = '2'; enrolledLearnerIds = '[]'; waitlistedLearnerIds = '[]' }
Test-Case 'TC-02' 'enroll alice with seats free' (Invoke-Enroll 'alice') 201 @{ status = 'ENROLLED'; learnerId = 'alice'; waitlistPosition = 'null' }
Test-Case 'TC-03' 'enroll bob to exact capacity' (Invoke-Enroll 'bob') 201 @{ status = 'ENROLLED'; learnerId = 'bob' }
Test-Case 'TC-04' 'carol waitlisted at position 1' (Invoke-Enroll 'carol') 202 @{ status = 'WAITLISTED'; waitlistPosition = '1' }
Test-Case 'TC-05' 'dave waitlisted at position 2' (Invoke-Enroll 'dave') 202 @{ status = 'WAITLISTED'; waitlistPosition = '2' }
Test-Case 'TC-06' 'duplicate enroll of enrolled alice' (Invoke-Enroll 'alice') 200 @{ status = 'ALREADY_ENROLLED' }
Test-Case 'TC-07' 'duplicate enroll of waitlisted carol keeps position' (Invoke-Enroll 'carol') 200 @{ status = 'ALREADY_WAITLISTED'; waitlistPosition = '1' }
Test-Case 'TC-08' 'erin fails prerequisite when full' (Invoke-Enroll 'erin') 422 @{ code = 'PREREQUISITE_NOT_MET'; status = '422' }
Test-Case 'TC-09' 'unknown learner' (Invoke-Enroll 'zed') 404 @{ code = 'LEARNER_NOT_FOUND' }
Test-Case 'TC-10' 'unknown offering' (Send-Request 'POST' "$BaseUrl/api/offerings/CS999/enrollments" '{"learnerId":"alice"}') 404 @{ code = 'OFFERING_NOT_FOUND' }
Test-Case 'TC-11' 'blank learnerId' (Send-Request 'POST' "$Offering/enrollments" '{"learnerId":""}') 400 @{ code = 'INVALID_REQUEST' }
Test-Case 'TC-12' 'malformed JSON' (Send-Request 'POST' "$Offering/enrollments" '{"learnerId":') 400 @{ code = 'INVALID_REQUEST' }
Test-Case 'TC-13' 'wrong content type' (Send-Request 'POST' "$Offering/enrollments" 'learnerId=alice' 'text/plain') 415 @{ code = 'UNSUPPORTED_MEDIA_TYPE' }
Test-Case 'TC-14' 'drop enrolled alice promotes carol' (Invoke-Drop 'alice') 200 @{ status = 'DROPPED'; promotedLearnerId = 'carol'; removedIneligibleLearnerIds = '[]' }
Test-Case 'TC-15' 'repeated drop of alice' (Invoke-Drop 'alice') 409 @{ code = 'NOT_REGISTERED' }
Test-Case 'TC-16' 'no second promotion' (Send-Request 'GET' $Offering) 200 @{ enrolledCount = '2'; enrolledLearnerIds = '[bob,carol]'; waitlistedLearnerIds = '[dave]' }
Test-Case 'TC-17' 'drop waitlisted dave, no promotion' (Invoke-Drop 'dave') 200 @{ status = 'REMOVED_FROM_WAITLIST'; promotedLearnerId = 'null' }
Test-Case 'TC-18' 'drop never-registered erin' (Invoke-Drop 'erin') 409 @{ code = 'NOT_REGISTERED' }
Test-Case 'TC-19' 'drop bob with empty waitlist frees a seat' (Invoke-Drop 'bob') 200 @{ status = 'DROPPED'; promotedLearnerId = 'null' }
Test-Case 'TC-20' 'erin fails prerequisite with a seat free' (Invoke-Enroll 'erin') 422 @{ code = 'PREREQUISITE_NOT_MET' }
Test-Case 'TC-21' 'freed seat reused by alice' (Invoke-Enroll 'alice') 201 @{ status = 'ENROLLED' }
Test-Case 'TC-22' 'final state' (Send-Request 'GET' $Offering) 200 @{ enrolledCount = '2'; seatsAvailable = '0'; enrolledLearnerIds = '[carol,alice]'; waitlistedLearnerIds = '[]' }

Write-Host "$($script:Passed) passed, $($script:Failed) failed"
if ($script:Failed -gt 0) { exit 1 }
exit 0
