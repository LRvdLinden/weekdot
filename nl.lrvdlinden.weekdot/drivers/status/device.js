'use strict';

const Homey = require('homey');

/** The values are set by the app (app.js updateStatusDevice) whenever Weekdot sends events or the clock ticks. */
class StatusDevice extends Homey.Device {
  async onInit() {
    this.homey.app.updateStatusDevice().catch(err => this.error(err));
  }
}

module.exports = StatusDevice;
