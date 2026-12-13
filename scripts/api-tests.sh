#!/usr/bin/env bash
# Runs the TC-01..TC-22 sequence from TEST_CASES.md against a running, freshly started app.
# Usage: bash scripts/api-tests.sh [BASE_URL]      (default http://localhost:8080)
# Needs only bash and curl. State is in memory: restart the app before every run.

BASE="${1:-http://localhost:8080}"
BASE="${BASE%/}"
OFFERING="$BASE/api/offerings/CS201"
PASSED=0
FAILED=0
STATUS=""
BODY=""

# call METHOD URL [BODY [CONTENT_TYPE]] -> sets STATUS and BODY
call() {
  local method="$1" url="$2" data="$3" ctype="${4:-application/json}" out
  if [ -n "$data" ]; then
    out=$(curl -s -m 15 -w '\n%{http_code}' -X "$method" -H "Content-Type: $ctype" --data-binary "$data" "$url")
  else
    out=$(curl -s -m 15 -w '\n%{http_code}' -X "$method" "$url")
  fi
  STATUS="${out##*$'\n'}"
  BODY="${out%$'\n'*}"
}

# jfield NAME -> value of a top-level JSON field in BODY (quotes removed; arrays as [a,b])
jfield() {
  printf '%s' "$BODY" | sed -n 's/.*"'"$1"'":\("[^"]*"\|\[[^]]*\]\|[^,}]*\).*/\1/p' | tr -d '"' | head -n 1
}

# check ID NAME EXPECTED_STATUS [field=value ...]
check() {
  local id="$1" name="$2" want="$3" problems="" pair f v got
  shift 3
  [ "$STATUS" = "$want" ] || problems="status $STATUS (expected $want)"
  for pair in "$@"; do
    f="${pair%%=*}"; v="${pair#*=}"
    got="$(jfield "$f")"
    [ "$got" = "$v" ] || problems="$problems; $f=$got (expected $v)"
  done
  if [ -z "$problems" ]; then
    echo "PASS $id $name"; PASSED=$((PASSED + 1))
  else
    echo "FAIL $id $name -- $problems"; FAILED=$((FAILED + 1))
  fi
}

enroll() { call POST "$OFFERING/enrollments" "{\"learnerId\":\"$1\"}"; }
drop()   { call DELETE "$OFFERING/enrollments/$1"; }

# Pre-flight: app reachable and in its fresh state
call GET "$OFFERING"
if [ "$STATUS" != "200" ]; then
  echo "ERROR: cannot reach $OFFERING (HTTP status '$STATUS'). Start the app first: mvn spring-boot:run"
  exit 2
fi
if [ "$(jfield enrolledCount)" != "0" ] || [ "$(jfield waitlistedLearnerIds)" != "[]" ]; then
  echo "ERROR: the offering is not in its fresh state (enrolledCount=$(jfield enrolledCount), waitlist=$(jfield waitlistedLearnerIds))."
  echo "State is kept in memory and there is no reset endpoint. Restart the app and run this script again."
  exit 3
fi

check TC-01 "get fresh offering" 200 offeringId=CS201 capacity=2 enrolledCount=0 seatsAvailable=2 enrolledLearnerIds='[]' waitlistedLearnerIds='[]'
enroll alice; check TC-02 "enroll alice with seats free" 201 status=ENROLLED learnerId=alice waitlistPosition=null
enroll bob;   check TC-03 "enroll bob to exact capacity" 201 status=ENROLLED learnerId=bob
enroll carol; check TC-04 "carol waitlisted at position 1" 202 status=WAITLISTED waitlistPosition=1
enroll dave;  check TC-05 "dave waitlisted at position 2" 202 status=WAITLISTED waitlistPosition=2
enroll alice; check TC-06 "duplicate enroll of enrolled alice" 200 status=ALREADY_ENROLLED
enroll carol; check TC-07 "duplicate enroll of waitlisted carol keeps position" 200 status=ALREADY_WAITLISTED waitlistPosition=1
enroll erin;  check TC-08 "erin fails prerequisite when full" 422 code=PREREQUISITE_NOT_MET status=422
enroll zed;   check TC-09 "unknown learner" 404 code=LEARNER_NOT_FOUND
call POST "$BASE/api/offerings/CS999/enrollments" '{"learnerId":"alice"}'
check TC-10 "unknown offering" 404 code=OFFERING_NOT_FOUND
call POST "$OFFERING/enrollments" '{"learnerId":""}'
check TC-11 "blank learnerId" 400 code=INVALID_REQUEST
call POST "$OFFERING/enrollments" '{"learnerId":'
check TC-12 "malformed JSON" 400 code=INVALID_REQUEST
call POST "$OFFERING/enrollments" 'learnerId=alice' 'text/plain'
check TC-13 "wrong content type" 415 code=UNSUPPORTED_MEDIA_TYPE
drop alice;   check TC-14 "drop enrolled alice promotes carol" 200 status=DROPPED promotedLearnerId=carol removedIneligibleLearnerIds='[]'
drop alice;   check TC-15 "repeated drop of alice" 409 code=NOT_REGISTERED
call GET "$OFFERING"
check TC-16 "no second promotion" 200 enrolledCount=2 enrolledLearnerIds='[bob,carol]' waitlistedLearnerIds='[dave]'
drop dave;    check TC-17 "drop waitlisted dave, no promotion" 200 status=REMOVED_FROM_WAITLIST promotedLearnerId=null
drop erin;    check TC-18 "drop never-registered erin" 409 code=NOT_REGISTERED
drop bob;     check TC-19 "drop bob with empty waitlist frees a seat" 200 status=DROPPED promotedLearnerId=null
enroll erin;  check TC-20 "erin fails prerequisite with a seat free" 422 code=PREREQUISITE_NOT_MET
enroll alice; check TC-21 "freed seat reused by alice" 201 status=ENROLLED
call GET "$OFFERING"
check TC-22 "final state" 200 enrolledCount=2 seatsAvailable=0 enrolledLearnerIds='[carol,alice]' waitlistedLearnerIds='[]'

echo "$PASSED passed, $FAILED failed"
[ "$FAILED" -eq 0 ]
