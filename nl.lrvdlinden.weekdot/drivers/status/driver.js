'use strict';

const Homey = require('homey');

/** 1.1.3: one "Weekdot status" device per Homey: number of events, events today, waiting items and the last update. */
class StatusDriver extends Homey.Driver {
  async onPairListDevices() {
    return [{ name: this.homey.__('status.device_name'), data: { id: 'weekdot-status' } }];
  }
}

module.exports = StatusDriver;
