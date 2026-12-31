Feature: Personal Finance microservice accounts and transactions verification

  Background:
    * url baseUrl

  Scenario: Unauthenticated personal-finance calls fail and authenticated user queries accounts and transactions
    * configure headers = null
    Given path '/api/finance/accounts'
    When method GET
    Then match [401, 403] contains responseStatus

    Given path '/api/finance/accounts'
    And header Authorization = 'Bearer ' + residentToken
    When method GET
    Then status 200

    Given path '/api/finance/transactions'
    And header Authorization = 'Bearer ' + residentToken
    When method GET
    Then status 200
