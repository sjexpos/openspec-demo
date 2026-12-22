*** Settings ***
Documentation     API tests that run against a WireMock mock of the booking API.
...               The mock makes tests fast, stable and runnable offline.
Library           RequestsLibrary
Library           Collections
Suite Setup       Start Session And Wait For Mock

*** Variables ***
${BASE_URL}       %{BASE_URL=http://localhost:7070}

*** Keywords ***
Start Session And Wait For Mock
    Create Session    api    ${BASE_URL}
    Wait Until Keyword Succeeds    5x    1s    GET On Session    api    /actuator/health    expected_status=200

*** Test Cases ***
Health Check Returns 200
    GET On Session    api    /actuator/health    expected_status=200
