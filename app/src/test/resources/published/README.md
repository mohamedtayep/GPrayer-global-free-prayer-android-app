# Published prayer-time calendars (test fixtures)

Drop the published calendars here, then `MakkahPublishedCompareTest` reads them
from the test classpath instead of a folder on one machine. The test skips with
a clear message when a file is missing.

| file | city | country | days |
| --- | --- | --- | --- |
| `makkah-1448.csv` | Makkah | SA | 355 |
| `riyadh-1448.csv` | Riyadh | SA | 355 |
| `cairo-esa-2027.csv` | Cairo | EG | 365 |
| `alexandria-esa-2027.csv` | Alexandria | EG | 365 |
