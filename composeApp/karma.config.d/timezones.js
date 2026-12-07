// Register named IANA zones before common tests construct their fixtures.
const timezoneData = require.resolve("@js-joda/timezone");
config.files.unshift(timezoneData);
config.preprocessors[timezoneData] = ["webpack"];
