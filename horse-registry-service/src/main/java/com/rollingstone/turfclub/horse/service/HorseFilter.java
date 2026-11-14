package com.rollingstone.turfclub.horse.service;

/** Grid filter for /horses (all values optional). withdrawn: true = under medical withdrawal now. */
public record HorseFilter(String q, String status, String sex, String breed, Boolean withdrawn) {
}
